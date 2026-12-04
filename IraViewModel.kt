package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.FirebaseBootstrap
import com.example.ai.IraAiService
import com.example.data.IraMemoryRepository
import com.example.model.ActiveOrb
import com.example.model.CharacterMode
import com.example.model.IraAnimState
import com.example.model.IraMemorySnapshot
import com.example.model.YourWorldPick
import com.example.voice.IraVoiceManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "IraViewModel"

data class IraUiState(
    val animState: IraAnimState = IraAnimState.IDLE,
    val liveUserTranscript: String = "",
    val iraDisplayText: String = "",
    val statusNotice: String? = null,
    val isListeningHeld: Boolean = false,
    val voiceEnergy: Float = 0f,
    val activeOrbs: Set<ActiveOrb> = emptySet(),
    val memory: IraMemorySnapshot = IraMemorySnapshot(),
    val yourWorldLoading: Boolean = false,
    val yourWorldError: String? = null,
    val speechAvailable: Boolean = true,
    val showTypeSheet: Boolean = false
)

class IraViewModel(application: Application) : AndroidViewModel(application) {

    private val memoryRepository = IraMemoryRepository(application.applicationContext)
    private val aiService = IraAiService(application.applicationContext)
    private val voiceManager = IraVoiceManager(application.applicationContext, viewModelScope)

    private val _uiState = MutableStateFlow(IraUiState())
    val uiState: StateFlow<IraUiState> = _uiState.asStateFlow()

    private var activeAiJob: Job? = null
    private var greetingJob: Job? = null
    private var memoryExtractionJob: Job? = null
    private var yourWorldJob: Job? = null
    private var orbDecayJob: Job? = null

    private var greetingAttempted = false
    private var conversationTurnId = 0L
    private var memoryResetGeneration = 0L
    private var lastExtractedMessage: String? = null

    init {
        FirebaseBootstrap.ensureInitialized(application.applicationContext)
        wireVoiceCallbacks()
        observeMemory()
        observeVoiceEnergy()
    }

    private fun wireVoiceCallbacks() {
        voiceManager.onPartialSpeech = { partial ->
            _uiState.update { state ->
                if (state.animState == IraAnimState.LISTENING || state.isListeningHeld) {
                    state.copy(liveUserTranscript = partial, statusNotice = null)
                } else {
                    state
                }
            }
        }
        voiceManager.onFinalSpeech = { finalTranscript ->
            _uiState.update {
                it.copy(
                    liveUserTranscript = finalTranscript,
                    isListeningHeld = false
                )
            }
            sendMessageToIra(finalTranscript)
        }
        voiceManager.onListeningQuietlyEnded = {
            _uiState.update { state ->
                if (state.animState == IraAnimState.LISTENING || state.isListeningHeld) {
                    state.copy(
                        animState = IraAnimState.IDLE,
                        isListeningHeld = false
                    )
                } else {
                    state
                }
            }
        }
        voiceManager.onSpeechError = { friendlyError ->
            _uiState.update { state ->
                state.copy(
                    animState = if (state.animState == IraAnimState.LISTENING || state.isListeningHeld) {
                        IraAnimState.IDLE
                    } else {
                        state.animState
                    },
                    isListeningHeld = false,
                    statusNotice = friendlyError
                )
            }
        }
        voiceManager.onSpeakingWordProgress = { revealed ->
            _uiState.update { state ->
                if (state.animState == IraAnimState.SPEAKING) {
                    state.copy(iraDisplayText = revealed)
                } else {
                    state
                }
            }
        }
        voiceManager.onSpeakingFinished = {
            _uiState.update { state ->
                if (state.animState == IraAnimState.SPEAKING) {
                    state.copy(animState = IraAnimState.IDLE)
                } else {
                    state
                }
            }
        }
    }

    private fun observeMemory() {
        viewModelScope.launch {
            memoryRepository.memoryFlow.collect { snapshot ->
                _uiState.update {
                    it.copy(
                        memory = snapshot,
                        speechAvailable = voiceManager.isSpeechAvailable.value
                    )
                }
                if (!greetingAttempted) {
                    greetingAttempted = true
                    maybeGreetForToday(snapshot)
                }
            }
        }
    }

    private fun observeVoiceEnergy() {
        viewModelScope.launch {
            voiceManager.rmsLevel.collect { rms ->
                _uiState.update { it.copy(voiceEnergy = rms) }
            }
        }
    }

    private fun todayIso(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun maybeGreetForToday(snapshot: IraMemorySnapshot) {
        val today = todayIso()
        if (snapshot.lastGreetingDate == today) {
            val lastIra = snapshot.chatHistory.lastOrNull { !it.isUser }?.text.orEmpty()
            if (lastIra.isNotBlank()) {
                _uiState.update { state ->
                    if (state.animState == IraAnimState.IDLE && state.iraDisplayText.isBlank()) {
                        state.copy(iraDisplayText = lastIra)
                    } else {
                        state
                    }
                }
            }
            return
        }

        val greetingTurnId = conversationTurnId
        greetingJob?.cancel()
        greetingJob = viewModelScope.launch {
            delay(450L)
            if (greetingTurnId != conversationTurnId || _uiState.value.animState != IraAnimState.IDLE) {
                return@launch
            }

            pulseOrbs(
                buildSet {
                    add(ActiveOrb.CHARACTER)
                    if (snapshot.userName.isNotBlank() || snapshot.facts.isNotEmpty()) {
                        add(ActiveOrb.MEMORY)
                    }
                }
            )
            _uiState.update { state ->
                if (greetingTurnId == conversationTurnId && state.animState == IraAnimState.IDLE) {
                    state.copy(animState = IraAnimState.THINKING)
                } else {
                    return@launch
                }
            }

            try {
                val greeting = aiService.generateDailyGreeting(snapshot)
                if (greetingTurnId != conversationTurnId) return@launch

                if (greeting.isNotBlank()) {
                    runCatching {
                        memoryRepository.markGreetingShown(today)
                        memoryRepository.appendIraOnlyMessage(greeting)
                    }.onFailure { err ->
                        Log.w(TAG, "Failed to persist greeting metadata: ${err.message}")
                    }

                    if (greetingTurnId == conversationTurnId && _uiState.value.animState == IraAnimState.THINKING) {
                        _uiState.update {
                            it.copy(
                                animState = IraAnimState.SPEAKING,
                                iraDisplayText = ""
                            )
                        }
                        voiceManager.speak(greeting, flush = true)
                    }
                } else if (greetingTurnId == conversationTurnId && _uiState.value.animState == IraAnimState.THINKING) {
                    _uiState.update { it.copy(animState = IraAnimState.IDLE) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Greeting skipped due to error: ${e.message}")
                if (greetingTurnId == conversationTurnId) {
                    _uiState.update { state ->
                        if (state.animState == IraAnimState.THINKING || state.animState == IraAnimState.IDLE) {
                            state.copy(
                                animState = IraAnimState.IDLE,
                                iraDisplayText = if (snapshot.userName.isNotBlank()) {
                                    "नमस्ते ${snapshot.userName}, कैसे हैं आप?"
                                } else {
                                    "नमस्ते! मैं इरा हूँ, बताइए आज क्या बात करनी है?"
                                }
                            )
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    fun onMicToggleTap() {
        val current = _uiState.value
        if (current.animState == IraAnimState.LISTENING || current.isListeningHeld) {
            _uiState.update {
                it.copy(
                    isListeningHeld = false,
                    animState = if (it.liveUserTranscript.isNotBlank()) IraAnimState.THINKING else IraAnimState.IDLE
                )
            }
            voiceManager.stopAndCommitCollected()
        } else {
            // Cancel any ongoing greeting, AI turn, or TTS immediately before listening
            conversationTurnId++
            greetingJob?.cancel()
            activeAiJob?.cancel()
            voiceManager.stopSpeaking()
            _uiState.update {
                it.copy(
                    animState = IraAnimState.LISTENING,
                    isListeningHeld = true,
                    liveUserTranscript = "",
                    statusNotice = null
                )
            }
            voiceManager.startContinuousListening()
        }
    }

    fun stopAllVoiceActivity() {
        conversationTurnId++
        greetingJob?.cancel()
        activeAiJob?.cancel()
        voiceManager.stopSpeaking()
        voiceManager.cancelListening()
        _uiState.update {
            it.copy(
                animState = IraAnimState.IDLE,
                isListeningHeld = false
            )
        }
    }

    fun onMicPermissionDenied() {
        _uiState.update {
            it.copy(
                animState = IraAnimState.IDLE,
                isListeningHeld = false,
                statusNotice = "माइक की अनुमति नहीं मिली, इसलिए मैं आपकी आवाज़ नहीं सुन पा रही हूँ। कृपया अनुमति दें या टाइप करके बात करें।"
            )
        }
    }

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun toggleTypeSheet(show: Boolean) {
        _uiState.update { it.copy(showTypeSheet = show) }
    }

    fun sendMessageToIra(userText: String) {
        val cleaned = userText.trim()
        if (cleaned.isBlank()) {
            _uiState.update { it.copy(animState = IraAnimState.IDLE) }
            return
        }

        val turnId = ++conversationTurnId
        val memGen = memoryResetGeneration
        greetingJob?.cancel()
        activeAiJob?.cancel()
        voiceManager.stopSpeaking()

        activeAiJob = viewModelScope.launch {
            val currentMemory = runCatching { memoryRepository.getSnapshot() }
                .getOrElse { _uiState.value.memory }

            if (turnId != conversationTurnId) return@launch

            val initialOrbs = buildSet {
                add(ActiveOrb.CHARACTER)
                if (currentMemory.facts.isNotEmpty() || currentMemory.userName.isNotBlank()) {
                    add(ActiveOrb.MEMORY)
                }
            }
            pulseOrbs(initialOrbs, holdMs = 4000L)

            _uiState.update {
                it.copy(
                    animState = IraAnimState.THINKING,
                    liveUserTranscript = cleaned,
                    iraDisplayText = "",
                    statusNotice = null,
                    showTypeSheet = false
                )
            }

            // Launch memory extraction independently so memory failures never cancel or delay chat responses.
            launchMemoryExtraction(
                userMessage = cleaned,
                snapshot = currentMemory,
                turnId = turnId,
                memGen = memGen
            )

            try {
                val reply = aiService.sendMessageStream(
                    userMessage = cleaned,
                    memory = currentMemory,
                    onPartialReply = { partial ->
                        _uiState.update { state ->
                            if (turnId == conversationTurnId && state.animState == IraAnimState.THINKING) {
                                state.copy(iraDisplayText = partial)
                            } else {
                                state
                            }
                        }
                    }
                )

                if (turnId != conversationTurnId) return@launch

                if (reply.isBlank()) {
                    _uiState.update {
                        it.copy(
                            animState = IraAnimState.IDLE,
                            statusNotice = "अरे, मुझे अभी जवाब बनाने में थोड़ी दिक्कत आई। फिर से बोलिए?"
                        )
                    }
                    return@launch
                }

                runCatching {
                    if (memGen == memoryResetGeneration) {
                        memoryRepository.appendExchange(cleaned, reply)
                    }
                }.onFailure { err ->
                    Log.w(TAG, "Failed to persist chat exchange: ${err.message}")
                }

                if (turnId != conversationTurnId) return@launch

                _uiState.update {
                    it.copy(
                        animState = IraAnimState.SPEAKING,
                        iraDisplayText = ""
                    )
                }
                voiceManager.speak(reply, flush = true)
            } catch (e: TimeoutCancellationException) {
                if (turnId != conversationTurnId) return@launch
                Log.e(TAG, "Chat timed out", e)
                _uiState.update {
                    it.copy(
                        animState = IraAnimState.IDLE,
                        statusNotice = "थोड़ा ज़्यादा समय लग रहा है, कृपया एक बार फिर बोलिए।"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (turnId != conversationTurnId) return@launch
                Log.e(TAG, "Chat generation failed", e)
                _uiState.update {
                    it.copy(
                        animState = IraAnimState.IDLE,
                        statusNotice = "अरे, अभी कनेक्शन में थोड़ी दिक्कत आ गई। (${e.localizedMessage ?: "error"})"
                    )
                }
            }
        }
    }

    private fun launchMemoryExtraction(
        userMessage: String,
        snapshot: IraMemorySnapshot,
        turnId: Long,
        memGen: Long
    ) {
        val normalized = userMessage.trim().lowercase(Locale.ROOT)
        if (normalized == lastExtractedMessage) {
            return
        }
        lastExtractedMessage = normalized

        memoryExtractionJob?.cancel()
        memoryExtractionJob = viewModelScope.launch {
            try {
                val extracted = aiService.extractUserMemory(
                    userMessage = userMessage,
                    existingName = snapshot.userName,
                    existingFacts = snapshot.facts
                )
                if (memGen != memoryResetGeneration) return@launch

                runCatching {
                    if (!extracted.detectedName.isNullOrBlank() && snapshot.userName.isBlank()) {
                        memoryRepository.saveUserName(extracted.detectedName)
                    }
                    if (extracted.newFacts.isNotEmpty()) {
                        memoryRepository.addFacts(extracted.newFacts)
                    }
                }.onFailure { err ->
                    Log.w(TAG, "Memory storage skipped: ${err.message}")
                }

                if (turnId == conversationTurnId) {
                    val updatedOrbs = buildSet {
                        add(ActiveOrb.CHARACTER)
                        if (extracted.newFacts.isNotEmpty() || extracted.detectedName != null || snapshot.facts.isNotEmpty()) {
                            add(ActiveOrb.MEMORY)
                        }
                        if (extracted.isTeachingOrSkill) {
                            add(ActiveOrb.SKILLS)
                        }
                    }
                    pulseOrbs(updatedOrbs, holdMs = 3500L)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Independent memory extraction failed harmlessly: ${e.message}")
            }
        }
    }

    fun loadYourWorldIfNeeded(forceRefresh: Boolean = false) {
        val current = _uiState.value
        if (current.yourWorldLoading) return

        val today = todayIso()
        val cached = current.memory.yourWorldData
        val hasEnoughFacts = current.memory.facts.size >= 2

        if (!forceRefresh && cached != null && cached.dateIso == today) {
            if (!cached.needsMoreInfo || !hasEnoughFacts) {
                return
            }
        }

        val memGen = memoryResetGeneration
        yourWorldJob?.cancel()
        yourWorldJob = viewModelScope.launch {
            _uiState.update { it.copy(yourWorldLoading = true, yourWorldError = null) }
            pulseOrbs(setOf(ActiveOrb.MEMORY, ActiveOrb.SKILLS), holdMs = 5000L)
            try {
                val snapshot = memoryRepository.getSnapshot()
                val fresh = aiService.generateYourWorld(today, snapshot)
                if (memGen != memoryResetGeneration) return@launch

                memoryRepository.saveYourWorldData(fresh)
                _uiState.update { it.copy(yourWorldLoading = false, yourWorldError = null) }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Your World timed out", e)
                _uiState.update {
                    it.copy(
                        yourWorldLoading = false,
                        yourWorldError = "आज के अपडेट ढूँढने में समय लग रहा है, कृपया फिर कोशिश करें।"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Your World failed", e)
                _uiState.update {
                    it.copy(
                        yourWorldLoading = false,
                        yourWorldError = "आज की जानकारी नहीं मिल पाई: ${e.localizedMessage ?: "नेटवर्क त्रुटि"}"
                    )
                }
            }
        }
    }

    fun openYourWorldPickConversation(pick: YourWorldPick) {
        pulseOrbs(setOf(ActiveOrb.MEMORY, ActiveOrb.SKILLS, ActiveOrb.CHARACTER), holdMs = 4000L)
        val prompt = "मुझे आज के 'Your World' से '${pick.title}' के बारे में बताओ। इसका सार था: ${pick.summary}"
        sendMessageToIra(prompt)
    }

    fun saveUserName(name: String) {
        viewModelScope.launch {
            runCatching { memoryRepository.saveUserName(name) }
                .onFailure { Log.w(TAG, "Failed to save user name: ${it.message}") }
            pulseOrbs(setOf(ActiveOrb.MEMORY, ActiveOrb.CHARACTER), holdMs = 2500L)
        }
    }

    fun setCharacterMode(mode: CharacterMode) {
        viewModelScope.launch {
            runCatching { memoryRepository.setCharacterMode(mode) }
                .onFailure { Log.w(TAG, "Failed to save character mode: ${it.message}") }
            pulseOrbs(setOf(ActiveOrb.CHARACTER), holdMs = 2500L)
        }
    }

    fun clearMemory() {
        conversationTurnId++
        memoryResetGeneration++
        lastExtractedMessage = null
        greetingJob?.cancel()
        activeAiJob?.cancel()
        memoryExtractionJob?.cancel()
        yourWorldJob?.cancel()
        voiceManager.stopSpeaking()
        voiceManager.cancelListening()

        viewModelScope.launch {
            runCatching { memoryRepository.clearMemory() }
                .onFailure { Log.w(TAG, "Failed to clear memory store: ${it.message}") }
            _uiState.update {
                it.copy(
                    animState = IraAnimState.IDLE,
                    isListeningHeld = false,
                    liveUserTranscript = "",
                    iraDisplayText = "मेमोरी साफ़ हो गई है। चलिए, नए सिरे से बात शुरू करते हैं!",
                    statusNotice = null,
                    yourWorldLoading = false,
                    yourWorldError = null,
                    activeOrbs = emptySet()
                )
            }
        }
    }

    private fun pulseOrbs(orbs: Set<ActiveOrb>, holdMs: Long = 2800L) {
        orbDecayJob?.cancel()
        _uiState.update { it.copy(activeOrbs = orbs) }
        orbDecayJob = viewModelScope.launch {
            delay(holdMs)
            _uiState.update { it.copy(activeOrbs = emptySet()) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
