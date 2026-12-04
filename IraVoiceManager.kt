package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sin

private const val TAG = "IraVoiceManager"
private const val SILENCE_COMMIT_MS = 2500L
private const val MAX_ERROR_RESTARTS = 3
private const val MAX_EMPTY_RESTARTS = 3

data class SpeechChunk(
    val text: String,
    val startOffset: Int,
    val endOffset: Int,
    val pitch: Float,
    val rate: Float,
    val pauseAfterMs: Long,
    val isEnglishOnly: Boolean
)

private data class QueuedUtterance(
    val sessionId: Long,
    val text: String,
    val startOffset: Int,
    val endOffset: Int,
    val isPause: Boolean,
    var isFinal: Boolean,
    val isEnglishOnly: Boolean
)

private data class PendingSpeechRequest(
    val text: String,
    val flush: Boolean,
    val sessionId: Long
)

/**
 * Pure-Kotlin helpers for deduplicated speech transcript assembly and natural Hindi/English TTS prosody.
 */
object IraTranscriptUtils {
    fun mergeSegment(existing: String, incomingSegment: String): String {
        val base = existing.trim()
        val incoming = incomingSegment.trim()
        if (incoming.isEmpty()) return base
        if (base.isEmpty()) return incoming

        if (base.equals(incoming, ignoreCase = true)) {
            return base
        }
        // Some OEM speech engines emit cumulative results that already contain the previous segment.
        if (incoming.length > base.length && incoming.startsWith(base, ignoreCase = true)) {
            return incoming
        }
        // Guard against duplicate tail segments on partial/error/result overlap.
        if (base.endsWith(incoming, ignoreCase = true)) {
            val boundaryIndex = base.length - incoming.length
            if (boundaryIndex == 0 || base[boundaryIndex - 1].isWhitespace()) {
                return base
            }
        }
        return "$base $incoming"
    }

    fun combineTranscript(accumulated: String, partialTail: String): String {
        return mergeSegment(accumulated, partialTail)
    }
}

object IraSpeechProsody {
    private val sentenceRegex = Regex("[^।.?!]+[।.?!]*")

    fun buildExpressiveChunks(fullText: String): List<SpeechChunk> {
        val clean = fullText.trim()
        if (clean.isEmpty()) return emptyList()

        val rawMatches = sentenceRegex.findAll(clean).toList()
        if (rawMatches.isEmpty()) {
            return listOf(classifyChunkProsody(clean, 0, clean.length, pauseAfterMs = 0L))
        }

        val chunks = mutableListOf<SpeechChunk>()
        for (m in rawMatches) {
            val rawSlice = m.value
            val trimmed = rawSlice.trim()
            if (trimmed.isEmpty()) continue
            val leadingSpaces = rawSlice.indexOf(trimmed.first())
            val start = m.range.first + leadingSpaces
            val end = start + trimmed.length

            // Split long comma clauses (> 75 chars) for natural breathing rhythm
            if (trimmed.length > 75 && trimmed.contains(',')) {
                val commaIdx = trimmed.indexOf(',', startIndex = 24)
                if (commaIdx in 24 until (trimmed.length - 12)) {
                    val part1 = trimmed.substring(0, commaIdx + 1).trim()
                    val part2 = trimmed.substring(commaIdx + 1).trim()
                    if (part1.isNotEmpty() && part2.isNotEmpty()) {
                        val afterComma = trimmed.substring(commaIdx + 1)
                        val part2Start = start + commaIdx + 1 + afterComma.indexOf(part2.first())
                        chunks.add(classifyChunkProsody(part1, start, start + part1.length, pauseAfterMs = 150L))
                        chunks.add(classifyChunkProsody(part2, part2Start, end, pauseAfterMs = 230L))
                        continue
                    }
                }
            }

            val pauseMs = when {
                trimmed.endsWith("?") -> 250L
                trimmed.endsWith("!") -> 220L
                else -> 210L
            }
            chunks.add(classifyChunkProsody(trimmed, start, end, pauseAfterMs = pauseMs))
        }
        return chunks
    }

    fun classifyChunkProsody(
        phrase: String,
        startOffset: Int,
        endOffset: Int,
        pauseAfterMs: Long
    ): SpeechChunk {
        val lower = phrase.lowercase(Locale.ROOT)
        val hasDevanagari = phrase.any { it in '\u0900'..'\u097F' }
        val isEnglishOnly = !hasDevanagari && phrase.any { it in 'a'..'z' || it in 'A'..'Z' }

        val isWarmGreetingOrDelight = phrase.endsWith("!") ||
            listOf("नमस्ते", "अरे वाह", "वाह", "बहुत अच्छा", "शुभ", "hello", "hey", "great", "wonderful", "glad")
                .any { lower.contains(it) }

        val isEmpatheticOrSoft = listOf("थक", "उदास", "परेशान", "चिंता", "आराम", "माफ़", "हम्म", "समझ", "sorry", "tired", "relax", "care")
            .any { lower.contains(it) }

        val isQuestion = phrase.endsWith("?")

        val (pitch, rate) = when {
            isEmpatheticOrSoft -> 1.02f to 0.90f
            isWarmGreetingOrDelight -> 1.09f to 0.96f
            isQuestion -> 1.08f to 0.95f
            else -> 1.05f to 0.95f
        }

        return SpeechChunk(
            text = phrase,
            startOffset = startOffset,
            endOffset = endOffset,
            pitch = pitch,
            rate = rate,
            pauseAfterMs = pauseAfterMs,
            isEnglishOnly = isEnglishOnly
        )
    }
}

class IraVoiceManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null

    @Volatile
    private var isTtsReady = false

    @Volatile
    private var ttsInitFailed = false

    @Volatile
    private var pendingSpeech: PendingSpeechRequest? = null

    @Volatile
    private var isReleased = false

    // Locked female voice identities so Ira never switches randomly to a male voice
    @Volatile
    private var lockedHindiFemaleVoice: Voice? = null

    @Volatile
    private var lockedEnglishFemaleVoice: Voice? = null

    @Volatile
    private var activeSpeakSessionId: Long = 0L

    private val utteranceMap = ConcurrentHashMap<String, QueuedUtterance>()

    // Voice recognition state & monotonic session tokens to prevent stale callbacks/duplicate commits
    private var userMicShouldBeOn = false
    private var recognizerSessionActive = false
    private var listeningGeneration = 0L
    private var activeRecognizerGeneration = 0L
    private var hasCommittedCurrentSession = false
    private var consecutiveErrorRestarts = 0
    private var consecutiveEmptyRestarts = 0
    private var accumulatedTranscript = ""
    private var lastPartialTranscript = ""

    private var silenceCommitJob: Job? = null
    private var restartRunnable: Runnable? = null
    private var wordRevealJob: Job? = null
    private var speakingPulseJob: Job? = null
    private var ttsPendingTimeoutJob: Job? = null

    @Volatile
    private var receivedRangeStart = false

    private val _isSpeechAvailable = MutableStateFlow(
        SpeechRecognizer.isRecognitionAvailable(context)
    )
    val isSpeechAvailable: StateFlow<Boolean> = _isSpeechAvailable.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    var onPartialSpeech: ((String) -> Unit)? = null
    var onFinalSpeech: ((String) -> Unit)? = null
    var onListeningQuietlyEnded: (() -> Unit)? = null
    var onSpeechError: ((String) -> Unit)? = null

    var onSpeakingWordProgress: ((revealedText: String) -> Unit)? = null
    var onSpeakingFinished: (() -> Unit)? = null

    @Volatile
    private var activeSpokenText: String = ""

    @Volatile
    private var wordImpulse: Float = 0f

    @Volatile
    private var isInBreathPause: Boolean = false

    init {
        initTts()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (isReleased) return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                val hindiLocale = Locale.forLanguageTag("hi-IN")
                val res = engine.setLanguage(hindiLocale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.w(TAG, "hi-IN TTS not fully supported; trying en-IN fallback")
                    val enRes = engine.setLanguage(Locale.forLanguageTag("en-IN"))
                    if (enRes == TextToSpeech.LANG_MISSING_DATA || enRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale.getDefault())
                    }
                }

                val allVoices = runCatching { engine.voices.orEmpty().toList() }.getOrElse { emptyList() }
                lockedHindiFemaleVoice = selectBestFemaleVoice(
                    voices = allVoices,
                    languageCode = "hi",
                    preferredTokens = listOf("hia", "hie", "hid", "cfn", "wavenet-a", "wavenet-d", "standard-a", "standard-d", "neural2-a", "neural2-d", "female", "f00"),
                    blockedTokens = listOf("hib", "hic", "wavenet-b", "wavenet-c", "standard-b", "standard-c", "male")
                )
                lockedEnglishFemaleVoice = selectBestFemaleVoice(
                    voices = allVoices,
                    languageCode = "en",
                    preferredCountry = "IN",
                    preferredTokens = listOf("ena", "enc", "ene", "sfg", "iol", "female", "f00", "wavenet-a", "wavenet-c", "wavenet-e"),
                    blockedTokens = listOf("enb", "end", "wavenet-b", "wavenet-d", "male")
                )

                lockedHindiFemaleVoice?.let {
                    engine.voice = it
                    Log.d(TAG, "Locked Hindi female voice: ${it.name} (quality=${it.quality})")
                } ?: Log.w(TAG, "No explicit female hi-IN voice found; using soft female pitch baseline")

                engine.setPitch(1.06f)
                engine.setSpeechRate(0.95f)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        if (isReleased) return
                        val info = utteranceId?.let { utteranceMap[it] } ?: return
                        if (info.sessionId != activeSpeakSessionId) return

                        if (info.isPause) {
                            isInBreathPause = true
                            return
                        }
                        isInBreathPause = false
                        startSpeakingPulse(info.sessionId)
                    }

                    override fun onRangeStart(
                        utteranceId: String?,
                        start: Int,
                        end: Int,
                        frame: Int
                    ) {
                        if (isReleased) return
                        val info = utteranceId?.let { utteranceMap[it] } ?: return
                        if (info.sessionId != activeSpeakSessionId || info.isPause) return

                        receivedRangeStart = true
                        isInBreathPause = false
                        triggerWordAmplitudeSpike()
                        val full = activeSpokenText
                        val globalEnd = (info.startOffset + end).coerceIn(0, full.length)
                        if (full.isNotEmpty() && globalEnd > 0) {
                            val clampedEnd = expandToWordEnd(full, globalEnd)
                            val expectedSession = info.sessionId
                            mainHandler.post {
                                if (!isReleased && expectedSession == activeSpeakSessionId) {
                                    onSpeakingWordProgress?.invoke(full.substring(0, clampedEnd))
                                }
                            }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (isReleased) return
                        val info = utteranceId?.let { utteranceMap.remove(it) } ?: return
                        // Ignore callbacks from stale/cancelled utterances so they never interrupt new speech
                        if (info.sessionId != activeSpeakSessionId) return

                        if (info.isFinal || utteranceMap.values.none { it.sessionId == info.sessionId }) {
                            finishSpeakingUi(info.sessionId)
                        } else if (!info.isPause && info.endOffset > 0 && info.endOffset <= activeSpokenText.length) {
                            val snapshot = activeSpokenText.substring(0, info.endOffset)
                            val expectedSession = info.sessionId
                            mainHandler.post {
                                if (!isReleased && expectedSession == activeSpeakSessionId) {
                                    onSpeakingWordProgress?.invoke(snapshot)
                                }
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        handleUtteranceError(utteranceId)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        handleUtteranceError(utteranceId)
                    }

                    private fun handleUtteranceError(utteranceId: String?) {
                        if (isReleased) return
                        val info = utteranceId?.let { utteranceMap.remove(it) } ?: return
                        if (info.sessionId != activeSpeakSessionId) return

                        if (info.isFinal || utteranceMap.values.none { it.sessionId == info.sessionId }) {
                            finishSpeakingUi(info.sessionId)
                        }
                    }
                })

                isTtsReady = true
                ttsInitFailed = false
                ttsPendingTimeoutJob?.cancel()
                val pending = pendingSpeech
                pendingSpeech = null
                if (pending != null && pending.sessionId == activeSpeakSessionId) {
                    runOnMain {
                        if (!isReleased && pending.sessionId == activeSpeakSessionId) {
                            enqueueSpeechChunks(pending.text, pending.flush, pending.sessionId)
                        }
                    }
                }
            } else {
                Log.e(TAG, "TextToSpeech init failed with status=$status")
                ttsInitFailed = true
            }
        }
    }

    private fun selectBestFemaleVoice(
        voices: List<Voice>,
        languageCode: String,
        preferredCountry: String? = null,
        preferredTokens: List<String>,
        blockedTokens: List<String>
    ): Voice? {
        val matchingLang = voices.filter { it.locale.language.equals(languageCode, ignoreCase = true) }
        if (matchingLang.isEmpty()) return null

        val nonMale = matchingLang.filter { voice ->
            val lower = voice.name.lowercase(Locale.ROOT)
            val isExplicitlyMale = blockedTokens.any { token ->
                Regex("(^|[-_#])$token($|[-_#0-9])").containsMatchIn(lower) ||
                    (token == "male" && lower.contains("male") && !lower.contains("female"))
            }
            !isExplicitlyMale
        }
        val pool = nonMale.ifEmpty { matchingLang }

        return pool.maxByOrNull { voice ->
            val lower = voice.name.lowercase(Locale.ROOT)
            var score = 0
            if (preferredCountry != null && voice.locale.country.equals(preferredCountry, ignoreCase = true)) {
                score += 40
            }
            if (preferredTokens.any { lower.contains(it) }) {
                score += 100
            }
            if (lower.contains("female") || lower.contains("f00")) {
                score += 30
            }
            if (!voice.isNetworkConnectionRequired) {
                score += 20
            }
            score += (voice.quality / 100) * 5
            score -= (voice.latency / 100)
            score
        }
    }

    private fun triggerWordAmplitudeSpike() {
        wordImpulse = 0.96f
    }

    fun speak(text: String, flush: Boolean = true) {
        if (isReleased) return
        runOnMain {
            if (isReleased) return@runOnMain
            val clean = text.trim()
            if (clean.isEmpty()) {
                val session = ++activeSpeakSessionId
                finishSpeakingUi(session)
                return@runOnMain
            }

            val sessionId = ++activeSpeakSessionId
            utteranceMap.clear()
            pendingSpeech = null
            ttsPendingTimeoutJob?.cancel()
            wordRevealJob?.cancel()
            speakingPulseJob?.cancel()

            if (flush && isTtsReady) {
                runCatching { tts?.stop() }
            }

            activeSpokenText = clean
            isInBreathPause = false
            receivedRangeStart = false

            // Fallback progressive word reveal if the device TTS engine doesn't emit onRangeStart
            wordRevealJob = scope.launch {
                val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (words.isEmpty()) {
                    if (sessionId == activeSpeakSessionId) {
                        onSpeakingWordProgress?.invoke(clean)
                    }
                    return@launch
                }
                val built = StringBuilder()
                for (index in words.indices) {
                    if (receivedRangeStart || sessionId != activeSpeakSessionId) {
                        return@launch
                    }
                    if (index > 0) built.append(' ')
                    built.append(words[index])
                    triggerWordAmplitudeSpike()
                    onSpeakingWordProgress?.invoke(built.toString())
                    val word = words[index]
                    val punctuationPause = when {
                        word.endsWith("।") || word.endsWith(".") || word.endsWith("?") || word.endsWith("!") -> 170L
                        word.endsWith(",") -> 95L
                        else -> 0L
                    }
                    val delayMs = (word.length * 46L).coerceIn(170L, 400L) + punctuationPause
                    delay(delayMs)
                }
            }

            if (ttsInitFailed) {
                startSpeakingPulse(sessionId)
                ttsPendingTimeoutJob = scope.launch {
                    wordRevealJob?.join()
                    delay(250L)
                    finishSpeakingUi(sessionId)
                }
                return@runOnMain
            }

            if (!isTtsReady) {
                pendingSpeech = PendingSpeechRequest(clean, flush, sessionId)
                startSpeakingPulse(sessionId)
                ttsPendingTimeoutJob = scope.launch {
                    delay(1800L)
                    if (!isTtsReady && sessionId == activeSpeakSessionId) {
                        pendingSpeech = null
                        wordRevealJob?.join()
                        delay(300L)
                        finishSpeakingUi(sessionId)
                    }
                }
                return@runOnMain
            }

            enqueueSpeechChunks(clean, flush, sessionId)
        }
    }

    private fun enqueueSpeechChunks(clean: String, flush: Boolean, sessionId: Long) {
        if (isReleased || sessionId != activeSpeakSessionId) return
        val engine = tts
        if (engine == null) {
            finishSpeakingUi(sessionId)
            return
        }

        val chunks = IraSpeechProsody.buildExpressiveChunks(clean)
        if (chunks.isEmpty()) {
            finishSpeakingUi(sessionId)
            return
        }

        var enqueueError = false
        val queuedIds = mutableListOf<String>()

        for (i in chunks.indices) {
            if (sessionId != activeSpeakSessionId) return
            val chunk = chunks[i]
            val isLastChunk = i == chunks.lastIndex
            val hasPause = chunk.pauseAfterMs > 0L && !isLastChunk
            val queueMode = if (i == 0 && flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD

            val targetVoice = if (chunk.isEnglishOnly && lockedEnglishFemaleVoice != null) {
                lockedEnglishFemaleVoice
            } else {
                lockedHindiFemaleVoice
            }
            if (targetVoice != null && engine.voice?.name != targetVoice.name) {
                runCatching { engine.voice = targetVoice }
            } else if (targetVoice == null) {
                val targetLocale = if (chunk.isEnglishOnly) {
                    Locale.forLanguageTag("en-IN")
                } else {
                    Locale.forLanguageTag("hi-IN")
                }
                runCatching { engine.language = targetLocale }
            }

            engine.setPitch(chunk.pitch)
            engine.setSpeechRate(chunk.rate)

            val utteranceId = UUID.randomUUID().toString()
            utteranceMap[utteranceId] = QueuedUtterance(
                sessionId = sessionId,
                text = chunk.text,
                startOffset = chunk.startOffset,
                endOffset = chunk.endOffset,
                isPause = false,
                isFinal = isLastChunk && !hasPause,
                isEnglishOnly = chunk.isEnglishOnly
            )

            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            val result = runCatching {
                engine.speak(chunk.text, queueMode, params, utteranceId)
            }.getOrDefault(TextToSpeech.ERROR)

            if (result == TextToSpeech.ERROR) {
                utteranceMap.remove(utteranceId)
                enqueueError = true
                break
            }
            queuedIds.add(utteranceId)

            if (hasPause) {
                val silenceId = UUID.randomUUID().toString()
                utteranceMap[silenceId] = QueuedUtterance(
                    sessionId = sessionId,
                    text = "",
                    startOffset = chunk.endOffset,
                    endOffset = chunk.endOffset,
                    isPause = true,
                    isFinal = false,
                    isEnglishOnly = chunk.isEnglishOnly
                )
                val silenceResult = runCatching {
                    engine.playSilentUtterance(chunk.pauseAfterMs, TextToSpeech.QUEUE_ADD, silenceId)
                }.getOrDefault(TextToSpeech.ERROR)
                if (silenceResult == TextToSpeech.ERROR) {
                    utteranceMap.remove(silenceId)
                } else {
                    queuedIds.add(silenceId)
                }
            }
        }

        if (enqueueError) {
            Log.w(TAG, "TTS speak returned ERROR; finishing gracefully")
            val lastQueuedId = queuedIds.lastOrNull()
            if (lastQueuedId != null && utteranceMap.containsKey(lastQueuedId)) {
                // Ensure the last successfully queued utterance finishes the speaking UI cleanly
                utteranceMap[lastQueuedId]?.isFinal = true
                startSpeakingPulse(sessionId)
            } else {
                startSpeakingPulse(sessionId)
                scope.launch {
                    wordRevealJob?.join()
                    delay(200L)
                    finishSpeakingUi(sessionId)
                }
            }
        } else {
            startSpeakingPulse(sessionId)
        }
    }

    fun stopSpeaking() {
        runOnMain {
            activeSpeakSessionId++
            pendingSpeech = null
            ttsPendingTimeoutJob?.cancel()
            utteranceMap.clear()
            isInBreathPause = false
            wordRevealJob?.cancel()
            speakingPulseJob?.cancel()
            wordImpulse = 0f
            _rmsLevel.value = 0f
            if (isTtsReady) {
                runCatching { tts?.stop() }
            }
        }
    }

    private fun startSpeakingPulse(sessionId: Long) {
        if (sessionId != activeSpeakSessionId) return
        if (speakingPulseJob?.isActive == true) return
        speakingPulseJob = scope.launch {
            var phase = 0f
            while (sessionId == activeSpeakSessionId && !isReleased) {
                phase += 0.27f
                wordImpulse = (wordImpulse * 0.78f).coerceAtLeast(0f)
                if (isInBreathPause) {
                    _rmsLevel.value = (_rmsLevel.value * 0.72f).coerceAtLeast(0.05f)
                } else {
                    val syllable3Hz = (sin(phase * 1.15f) + 1f) * 0.5f
                    val syllable5Hz = (sin(phase * 1.90f + 0.9f) + 1f) * 0.5f
                    val cadence = 0.24f + 0.26f * syllable3Hz + 0.18f * syllable5Hz
                    _rmsLevel.value = (cadence + wordImpulse * 0.44f).coerceIn(0.16f, 1f)
                }
                delay(33L)
            }
        }
    }

    private fun finishSpeakingUi(expectedSessionId: Long) {
        if (expectedSessionId != activeSpeakSessionId) return
        val full = activeSpokenText
        mainHandler.post {
            if (isReleased || expectedSessionId != activeSpeakSessionId) return@post
            speakingPulseJob?.cancel()
            wordRevealJob?.cancel()
            ttsPendingTimeoutJob?.cancel()
            utteranceMap.clear()
            isInBreathPause = false
            _rmsLevel.value = 0f
            if (full.isNotEmpty()) {
                onSpeakingWordProgress?.invoke(full)
            }
            onSpeakingFinished?.invoke()
        }
    }

    private fun expandToWordEnd(full: String, endIndex: Int): Int {
        var idx = endIndex.coerceIn(0, full.length)
        while (idx < full.length && !full[idx].isWhitespace()) {
            idx++
        }
        return idx
    }

    fun startContinuousListening() {
        if (isReleased) return
        runOnMain {
            if (isReleased) return@runOnMain
            stopSpeaking()
            silenceCommitJob?.cancel()
            restartRunnable?.let { mainHandler.removeCallbacks(it) }
            listeningGeneration++
            activeRecognizerGeneration++
            hasCommittedCurrentSession = false
            consecutiveErrorRestarts = 0
            consecutiveEmptyRestarts = 0
            accumulatedTranscript = ""
            lastPartialTranscript = ""

            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _isSpeechAvailable.value = false
                userMicShouldBeOn = false
                onSpeechError?.invoke("इस फ़ोन पर वॉइस पहचान उपलब्ध नहीं है, आप टाइप करके बात कर सकते हैं।")
                return@runOnMain
            }

            _isSpeechAvailable.value = true
            userMicShouldBeOn = true
            beginRecognitionSession(listeningGeneration)
        }
    }

    private fun beginRecognitionSession(expectedListeningGen: Long) {
        if (isReleased || !userMicShouldBeOn || expectedListeningGen != listeningGeneration) return
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(createRecognitionListener())
            }
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 60000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 60000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60000L)
        }

        val sessionRecognizerGen = ++activeRecognizerGeneration
        recognizerSessionActive = true
        runCatching {
            speechRecognizer?.startListening(intent)
        }.onFailure { err ->
            Log.e(TAG, "Failed to start SpeechRecognizer", err)
            if (sessionRecognizerGen == activeRecognizerGeneration) {
                recognizerSessionActive = false
            }
            scheduleAutoRestart(expectedListeningGen, delayMs = 450L)
        }
    }

    private fun recreateSpeechRecognizer() {
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun scheduleAutoRestart(expectedListeningGen: Long, delayMs: Long) {
        if (isReleased || !userMicShouldBeOn || expectedListeningGen != listeningGeneration) return
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            if (!isReleased && userMicShouldBeOn && !recognizerSessionActive && expectedListeningGen == listeningGeneration) {
                beginRecognitionSession(expectedListeningGen)
            }
        }
        restartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun scheduleSilenceCommitIfHasText(expectedListeningGen: Long) {
        if (expectedListeningGen != listeningGeneration || hasCommittedCurrentSession) return
        val collected = buildCurrentTranscript()
        if (collected.isBlank()) return

        silenceCommitJob?.cancel()
        silenceCommitJob = scope.launch {
            delay(SILENCE_COMMIT_MS)
            if (!isReleased && userMicShouldBeOn && expectedListeningGen == listeningGeneration && !hasCommittedCurrentSession) {
                stopAndCommitForGeneration(expectedListeningGen)
            }
        }
    }

    private fun buildCurrentTranscript(): String {
        return IraTranscriptUtils.combineTranscript(accumulatedTranscript, lastPartialTranscript)
    }

    fun stopAndCommitCollected() {
        runOnMain {
            if (isReleased) return@runOnMain
            stopAndCommitForGeneration(listeningGeneration)
        }
    }

    private fun stopAndCommitForGeneration(targetGen: Long) {
        if (targetGen != listeningGeneration || hasCommittedCurrentSession) return
        hasCommittedCurrentSession = true
        userMicShouldBeOn = false
        recognizerSessionActive = false
        activeRecognizerGeneration++
        listeningGeneration++
        silenceCommitJob?.cancel()
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        _rmsLevel.value = 0f

        val collected = buildCurrentTranscript()
        accumulatedTranscript = ""
        lastPartialTranscript = ""

        runCatching { speechRecognizer?.cancel() }

        if (collected.isNotBlank()) {
            onFinalSpeech?.invoke(collected)
        } else {
            onListeningQuietlyEnded?.invoke()
        }
    }

    fun cancelListening() {
        runOnMain {
            userMicShouldBeOn = false
            recognizerSessionActive = false
            hasCommittedCurrentSession = true
            listeningGeneration++
            activeRecognizerGeneration++
            silenceCommitJob?.cancel()
            restartRunnable?.let { mainHandler.removeCallbacks(it) }
            accumulatedTranscript = ""
            lastPartialTranscript = ""
            _rmsLevel.value = 0f
            runCatching { speechRecognizer?.cancel() }
        }
    }

    private fun appendSegment(segment: String) {
        accumulatedTranscript = IraTranscriptUtils.mergeSegment(accumulatedTranscript, segment)
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (isReleased || !userMicShouldBeOn) return
            consecutiveErrorRestarts = 0
        }

        override fun onBeginningOfSpeech() {
            if (isReleased || !userMicShouldBeOn) return
            consecutiveEmptyRestarts = 0
            consecutiveErrorRestarts = 0
            silenceCommitJob?.cancel()
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (isReleased || !userMicShouldBeOn || !recognizerSessionActive) return
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
            _rmsLevel.value = normalized
            if (rmsdB > 4.2f && silenceCommitJob?.isActive == true && buildCurrentTranscript().isNotBlank()) {
                scheduleSilenceCommitIfHasText(listeningGeneration)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _rmsLevel.value = 0f
            if (!isReleased && userMicShouldBeOn && buildCurrentTranscript().isNotBlank()) {
                scheduleSilenceCommitIfHasText(listeningGeneration)
            }
        }

        override fun onError(error: Int) {
            recognizerSessionActive = false
            _rmsLevel.value = 0f

            if (isReleased || !userMicShouldBeOn || hasCommittedCurrentSession) return
            val currentGen = listeningGeneration

            if (lastPartialTranscript.isNotBlank()) {
                appendSegment(lastPartialTranscript)
                lastPartialTranscript = ""
                onPartialSpeech?.invoke(buildCurrentTranscript())
                scheduleSilenceCommitIfHasText(currentGen)
            }

            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    userMicShouldBeOn = false
                    hasCommittedCurrentSession = true
                    listeningGeneration++
                    silenceCommitJob?.cancel()
                    onSpeechError?.invoke("माइक की अनुमति नहीं मिली, कृपया अनुमति दें।")
                }

                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (buildCurrentTranscript().isNotBlank()) {
                        // Text is already captured and silenceCommitJob is armed; allow at most 1 gentle continuation.
                        if (consecutiveEmptyRestarts < 1) {
                            consecutiveEmptyRestarts++
                            scheduleAutoRestart(currentGen, delayMs = 380L)
                        }
                    } else if (consecutiveEmptyRestarts < MAX_EMPTY_RESTARTS) {
                        consecutiveEmptyRestarts++
                        val backoffMs = 450L * consecutiveEmptyRestarts
                        scheduleAutoRestart(currentGen, delayMs = backoffMs)
                    } else {
                        stopAndCommitForGeneration(currentGen)
                    }
                }

                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_AUDIO -> {
                    recreateSpeechRecognizer()
                    if (consecutiveErrorRestarts < MAX_ERROR_RESTARTS) {
                        consecutiveErrorRestarts++
                        val backoffMs = 450L * consecutiveErrorRestarts
                        scheduleAutoRestart(currentGen, delayMs = backoffMs)
                    } else {
                        val collected = buildCurrentTranscript()
                        if (collected.isNotBlank()) {
                            stopAndCommitForGeneration(currentGen)
                        } else {
                            userMicShouldBeOn = false
                            hasCommittedCurrentSession = true
                            listeningGeneration++
                            onSpeechError?.invoke("माइक शुरू करने में थोड़ी दिक्कत आ रही है, कृपया एक बार फिर टैप करें।")
                        }
                    }
                }

                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                    if (consecutiveErrorRestarts < MAX_ERROR_RESTARTS) {
                        consecutiveErrorRestarts++
                        scheduleAutoRestart(currentGen, delayMs = 700L * consecutiveErrorRestarts)
                    } else {
                        val collected = buildCurrentTranscript()
                        if (collected.isNotBlank()) {
                            stopAndCommitForGeneration(currentGen)
                        } else {
                            userMicShouldBeOn = false
                            hasCommittedCurrentSession = true
                            listeningGeneration++
                            onSpeechError?.invoke("वॉइस पहचान के लिए इंटरनेट धीमा है, कृपया फिर कोशिश करें।")
                        }
                    }
                }

                else -> {
                    if (consecutiveErrorRestarts < MAX_ERROR_RESTARTS) {
                        consecutiveErrorRestarts++
                        scheduleAutoRestart(currentGen, delayMs = 400L * consecutiveErrorRestarts)
                    } else {
                        stopAndCommitForGeneration(currentGen)
                    }
                }
            }
        }

        override fun onResults(results: Bundle?) {
            recognizerSessionActive = false
            _rmsLevel.value = 0f
            if (isReleased || !userMicShouldBeOn || hasCommittedCurrentSession) return
            val currentGen = listeningGeneration

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
                .ifBlank { lastPartialTranscript.trim() }
            lastPartialTranscript = ""

            if (text.isNotEmpty()) {
                consecutiveEmptyRestarts = 0
                consecutiveErrorRestarts = 0
                appendSegment(text)
                onPartialSpeech?.invoke(buildCurrentTranscript())
            }

            if (userMicShouldBeOn && currentGen == listeningGeneration && !hasCommittedCurrentSession) {
                scheduleSilenceCommitIfHasText(currentGen)
                scheduleAutoRestart(currentGen, delayMs = 260L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (isReleased || !userMicShouldBeOn || hasCommittedCurrentSession) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotEmpty()) {
                consecutiveEmptyRestarts = 0
                consecutiveErrorRestarts = 0
                lastPartialTranscript = partial
                onPartialSpeech?.invoke(buildCurrentTranscript())
                scheduleSilenceCommitIfHasText(listeningGeneration)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    fun release() {
        isReleased = true
        runOnMain {
            activeSpeakSessionId++
            listeningGeneration++
            activeRecognizerGeneration++
            userMicShouldBeOn = false
            recognizerSessionActive = false
            hasCommittedCurrentSession = true
            pendingSpeech = null
            utteranceMap.clear()
            silenceCommitJob?.cancel()
            wordRevealJob?.cancel()
            speakingPulseJob?.cancel()
            ttsPendingTimeoutJob?.cancel()
            restartRunnable?.let { mainHandler.removeCallbacks(it) }
            _rmsLevel.value = 0f
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            runCatching { tts?.stop() }
            runCatching { tts?.shutdown() }
            tts = null
        }
    }
}
