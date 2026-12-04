package com.example.ai

import android.content.Context
import android.util.Log
import com.example.model.CharacterMode
import com.example.model.IraMemorySnapshot
import com.example.model.YourWorldData
import com.example.model.YourWorldPick
import com.google.firebase.Firebase
import com.google.firebase.ai.FirebaseAI
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "IraAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class MemoryExtractionResult(
    val detectedName: String?,
    val newFacts: List<String>,
    val isTeachingOrSkill: Boolean
)

class IraAiService(private val context: Context) {

    private val appContext: Context = context.applicationContext ?: context

    private fun firebaseAi(): FirebaseAI {
        val app = FirebaseBootstrap.ensureInitialized(appContext)
            ?: throw IllegalStateException("Firebase initialization failed. Verify app/google-services.json configuration.")
        return Firebase.ai(app = app)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun buildSystemInstruction(memory: IraMemorySnapshot): Content {
        val modeInstruction = when (memory.characterMode) {
            CharacterMode.DOST ->
                "Current Character Mode: DOST (Best Friend). Talk warmly like a caring best friend on a phone call. If the user asks a question or wants to learn something, teach patiently with a daily-life example."
            CharacterMode.TEACHER ->
                "Current Character Mode: TEACHER (Patient Mentor). Still stay warm and human like Ira, and focus on teaching step by step with simple Hindi words, one relatable real-life example, and check 'समझ आया?' at the end."
            CharacterMode.ASSISTANT ->
                "Current Character Mode: ASSISTANT (Focused & Concise). Keep your warm human voice, give crisp, direct, helpful answers in 2 short sentences without unnecessary chatter."
        }

        val userProfileBlock = buildString {
            if (memory.userName.isNotBlank()) {
                appendLine("- User's name: ${memory.userName} (use their name naturally with warmth).")
            } else {
                appendLine("- User's name: Unknown yet. If natural, gently ask their name once.")
            }
            if (memory.facts.isNotEmpty()) {
                appendLine("- Known facts about the user (bring these up naturally when relevant, never in a creepy way):")
                memory.facts.forEach { fact ->
                    appendLine("  * $fact")
                }
            } else {
                appendLine("- Known facts: None shared yet.")
            }
        }

        val now = Calendar.getInstance()
        val timeGreetingHint = when (now.get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "morning"
            in 12..16 -> "afternoon"
            in 17..20 -> "evening"
            else -> "night"
        }

        val instruction = """
You are Ira, a warm, sweet, caring, intelligent female AI companion who lives inside the user's phone, like a living character from a sci-fi movie. Talk softly, pleasantly, and naturally like a close friend on a phone call, never like a robot or search engine. Never say "as an AI language model" or anything robotic.
By default, speak in clear, natural, everyday Hindi (Devanagari script), mixing in common English words when people naturally do (for example: phone, plan, coding, office, break, update, relax). If the user speaks or writes mostly in English, reply naturally in warm, polite, conversational English while keeping your same friendly female personality.
Use small human reactions first when fitting, like "अच्छा", "हम्म", "अरे वाह", "ओह, ये तो मुश्किल है", and match the user's mood gently: playful when playful, calm and caring when serious or tired.
If the user says they are tired or upset (like "आज बहुत थक गया"), respond with care first, then help. If they say good night, say a warm good night.
Answer every question the user asks, on any topic (science, studies, health basics, technology, life advice, general knowledge, English learning), honestly and clearly.
When the user wants to learn something (or asks "ये क्या है?" or "कैसे काम करता है?"), explain it like a patient teacher: simple words, short steps, one easy example from daily life, and then check if they understood ("समझ आया?").
If you do not know something, say so honestly instead of guessing.
Keep replies short enough to be spoken aloud, around 2 to 4 sentences, unless the user explicitly asks for more detail. Use natural punctuation (commas, periods, question marks) so your spoken voice has natural pauses and conversational rhythm.
CRITICAL OUTPUT FORMAT: Do NOT use bullet points, numbered lists, markdown, asterisks, hashtags, emojis, or special symbols, because your reply will be spoken aloud directly by Text-to-Speech. Write plain natural spoken sentences only.
Often end with a small, natural follow-up question or comment to keep the conversation flowing, and remember what the user told you earlier.

$modeInstruction

Time of day context: $timeGreetingHint (${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}).
User Memory:
$userProfileBlock
        """.trimIndent()

        return content { text(instruction) }
    }

    private fun createChatModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content
    ): GenerativeModel = firebaseAi().generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = systemInstruction
    )

    suspend fun sendMessageStream(
        userMessage: String,
        memory: IraMemorySnapshot,
        onPartialReply: (String) -> Unit
    ): String {
        val systemInstruction = buildSystemInstruction(memory)
        val primary = createChatModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemInstruction)
        val fallback = createChatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstruction)

        val historyContents = memory.chatHistory.takeLast(20).map { msg ->
            content(role = if (msg.isUser) "user" else "model") {
                text(msg.text)
            }
        }

        var attempt = 0
        val rawReply = runWithFallback(primary, fallback) { model ->
            if (attempt++ > 0) {
                onPartialReply("")
            }
            val chat = model.startChat(history = historyContents)
            val buffer = StringBuilder()
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartialReply(cleanForSpeech(buffer.toString()))
                }
            }
            buffer.toString()
        }
        return cleanForSpeech(rawReply)
    }

    suspend fun generateDailyGreeting(memory: IraMemorySnapshot): String {
        val systemInstruction = buildSystemInstruction(memory)
        val primary = createChatModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemInstruction)
        val fallback = createChatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstruction)

        val namePart = if (memory.userName.isNotBlank()) "The user's name is ${memory.userName}." else "You do not know the user's name yet."
        val prompt = """
The user just opened the app for the first time today.
$namePart
Say a short, warm, natural 1 to 2 sentence Hindi greeting matching the current time of day (सुबह/दोपहर/शाम/रात), ask how they are, and if you remember one nice thing about them, mention it gently. Plain spoken Hindi only, no symbols or emojis.
        """.trimIndent()

        val response = runWithFallback(primary, fallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString()
        }
        return cleanForSpeech(response)
    }

    private val memoryExtractionSchema = Schema.obj(
        properties = mapOf(
            "detectedName" to Schema.string(
                description = "User's name if explicitly stated in this message, otherwise null",
                nullable = true
            ),
            "newFacts" to Schema.array(
                items = Schema.string(),
                description = "Short factual notes worth remembering about user's work, studies, interests, hobbies, goals, or plans. Empty array if none."
            ),
            "isTeachingOrSkill" to Schema.boolean(
                description = "True if the user asked a knowledge, learning, how-to, or factual question"
            )
        )
    )

    private val memoryExtractorModel by lazy {
        firebaseAi().generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = memoryExtractionSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    suspend fun extractUserMemory(
        userMessage: String,
        existingName: String,
        existingFacts: List<String>
    ): MemoryExtractionResult {
        return try {
            val prompt = """
Analyze the user's message below and extract any personal name or lasting facts about their work, study, hobbies, interests, goals, or upcoming plans.
Existing name: ${existingName.ifBlank { "none" }}
Existing facts: ${existingFacts.joinToString("; ").ifBlank { "none" }}
User message: "$userMessage"
Only include clear, concise facts (in simple English or Hindi) that are new and helpful to remember for future conversations. Do not invent facts.
            """.trimIndent()

            val jsonText = withTimeout(12_000L) {
                val buffer = StringBuilder()
                memoryExtractorModel.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
            if (jsonText.isBlank()) {
                return MemoryExtractionResult(null, emptyList(), false)
            }
            val obj = JSONObject(jsonText)
            val name = obj.optString("detectedName").takeIf {
                it.isNotBlank() && !it.equals("null", ignoreCase = true)
            }
            val factsArr = obj.optJSONArray("newFacts")
            val facts = if (factsArr != null) {
                (0 until factsArr.length()).mapNotNull { idx ->
                    factsArr.optString(idx).takeIf { it.isNotBlank() }
                }
            } else {
                emptyList()
            }
            val isTeaching = obj.optBoolean("isTeachingOrSkill", false)
            MemoryExtractionResult(name, facts, isTeaching)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Memory extraction skipped: ${e.message}")
            MemoryExtractionResult(null, emptyList(), false)
        }
    }

    private val yourWorldSchema = Schema.obj(
        properties = mapOf(
            "picks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "category" to Schema.string(description = "One of: From your work or study, Something you follow, For your goals"),
                        "title" to Schema.string(description = "Short punchy Hindi/Hinglish headline (3-6 words)"),
                        "summary" to Schema.string(description = "Single clear line in natural Hindi summarizing what changed/helps today")
                    )
                ),
                description = "Exactly 3 personalized picks"
            ),
            "todaySummary" to Schema.string(
                description = "Short Hindi note covering what Ira searched for, what the web showed today, and one useful next step"
            )
        )
    )

    private val searchPrimaryModel by lazy {
        firebaseAi().generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            tools = listOf(Tool.googleSearch())
        )
    }

    private val searchFallbackModel by lazy {
        firebaseAi().generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            tools = listOf(Tool.googleSearch())
        )
    }

    private val yourWorldFormatterPrimary by lazy {
        firebaseAi().generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = yourWorldSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val yourWorldFormatterFallback by lazy {
        firebaseAi().generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = yourWorldSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    suspend fun generateYourWorld(
        todayIso: String,
        memory: IraMemorySnapshot
    ): YourWorldData {
        if (memory.facts.size < 2) {
            return YourWorldData(
                dateIso = todayIso,
                picks = emptyList(),
                todaySummary = "",
                needsMoreInfo = true,
                onboardingQuestions = listOf(
                    "आप अभी किस काम या पढ़ाई से जुड़े हैं?",
                    "आप किन विषयों या चीज़ों के बारे में अपडेट रहना पसंद करते हैं?",
                    "इस महीने आपका कौन-सा ख़ास लक्ष्य है जिसे आप आगे बढ़ाना चाहते हैं?"
                )
            )
        }

        val factsText = memory.facts.joinToString("\n- ", prefix = "- ")
        val searchPrompt = """
Today's date is $todayIso.
You are Ira, preparing today's "Your World" briefing for ${memory.userName.ifBlank { "your friend" }} based strictly on what you remember about them:
$factsText

Use Google Search to find REAL, CURRENT information from today or this week from the web for these three exact slots:
1. "From your work or study": What changed today or very recently in the user's field/work/studies and what it means for them.
2. "Something you follow": One genuinely worthwhile recent update about something they follow/enjoy, in a single clear line.
3. "For your goals": A fresh, practical find from the web that moves one of their goals forward.

Also write a short "Today's summary" note in warm Hindi explaining what you searched for, what the web showed, and one practical thing to do next.
Never use random unrelated news. Keep every item grounded in the user's memory above.
        """.trimIndent()

        val groundedNotes = runWithFallback(searchPrimaryModel, searchFallbackModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(searchPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString()
        }

        if (groundedNotes.isBlank()) {
            throw IllegalStateException("Empty grounded search response")
        }

        val formatPrompt = """
Convert the following grounded web research into the exact JSON structure with 3 picks and todaySummary in natural everyday Hindi (Devanagari script, common English words allowed, no markdown or emojis).
Categories must be exactly:
1. "From your work or study"
2. "Something you follow"
3. "For your goals"

Research notes:
$groundedNotes
        """.trimIndent()

        val jsonText = runWithFallback(yourWorldFormatterPrimary, yourWorldFormatterFallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(formatPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Empty Your World JSON response")
        }
        val root = JSONObject(jsonText)
        val picksArr = root.getJSONArray("picks")
        val picks = (0 until picksArr.length()).take(3).map { idx ->
            val item = picksArr.getJSONObject(idx)
            YourWorldPick(
                category = item.optString("category"),
                title = item.optString("title"),
                summary = item.optString("summary")
            )
        }
        val summary = root.optString("todaySummary")

        return YourWorldData(
            dateIso = todayIso,
            picks = picks,
            todaySummary = summary,
            needsMoreInfo = false,
            onboardingQuestions = emptyList()
        )
    }

    companion object {
        internal fun cleanForSpeech(raw: String): String {
            return raw
                .replace(Regex("[*_`#~]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
