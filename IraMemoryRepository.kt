package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CharacterMode
import com.example.model.ChatMessage
import com.example.model.IraMemorySnapshot
import com.example.model.YourWorldData
import com.example.model.YourWorldPick
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.iraDataStore: DataStore<Preferences> by preferencesDataStore(name = "ira_memory_store")

class IraMemoryRepository(private val context: Context) {

    private object Keys {
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_FACTS = stringPreferencesKey("user_facts_json")
        val CHARACTER_MODE = stringPreferencesKey("character_mode")
        val LAST_GREETING_DATE = stringPreferencesKey("last_greeting_date")
        val YOUR_WORLD_JSON = stringPreferencesKey("your_world_json")
        val CHAT_HISTORY_JSON = stringPreferencesKey("chat_history_json")
    }

    val memoryFlow: Flow<IraMemorySnapshot> = context.iraDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            IraMemorySnapshot(
                userName = prefs[Keys.USER_NAME].orEmpty(),
                facts = parseStringList(prefs[Keys.USER_FACTS]),
                characterMode = CharacterMode.fromId(prefs[Keys.CHARACTER_MODE]),
                lastGreetingDate = prefs[Keys.LAST_GREETING_DATE].orEmpty(),
                yourWorldData = parseYourWorldData(prefs[Keys.YOUR_WORLD_JSON]),
                chatHistory = parseChatHistory(prefs[Keys.CHAT_HISTORY_JSON])
            )
        }

    suspend fun getSnapshot(): IraMemorySnapshot = memoryFlow.first()

    suspend fun saveUserName(name: String) {
        val cleaned = name.trim()
        context.iraDataStore.edit { prefs ->
            prefs[Keys.USER_NAME] = cleaned
        }
    }

    suspend fun setCharacterMode(mode: CharacterMode) {
        context.iraDataStore.edit { prefs ->
            prefs[Keys.CHARACTER_MODE] = mode.id
        }
    }

    suspend fun markGreetingShown(dateIso: String) {
        context.iraDataStore.edit { prefs ->
            prefs[Keys.LAST_GREETING_DATE] = dateIso
        }
    }

    suspend fun addFacts(newFacts: List<String>) {
        if (newFacts.isEmpty()) return
        context.iraDataStore.edit { prefs ->
            val existing = parseStringList(prefs[Keys.USER_FACTS]).toMutableList()
            newFacts.map { it.trim() }
                .filter { it.isNotBlank() }
                .forEach { candidate ->
                    val alreadyHas = existing.any { it.equals(candidate, ignoreCase = true) }
                    if (!alreadyHas) {
                        existing.add(candidate)
                    }
                }
            val capped = if (existing.size > MAX_STORED_FACTS) {
                existing.takeLast(MAX_STORED_FACTS)
            } else {
                existing
            }
            prefs[Keys.USER_FACTS] = serializeStringList(capped)
        }
    }

    suspend fun saveYourWorldData(data: YourWorldData) {
        context.iraDataStore.edit { prefs ->
            prefs[Keys.YOUR_WORLD_JSON] = serializeYourWorldData(data)
        }
    }

    suspend fun clearYourWorldCache() {
        context.iraDataStore.edit { prefs ->
            prefs.remove(Keys.YOUR_WORLD_JSON)
        }
    }

    suspend fun appendExchange(userText: String, iraReply: String) {
        context.iraDataStore.edit { prefs ->
            val history = parseChatHistory(prefs[Keys.CHAT_HISTORY_JSON]).toMutableList()
            if (userText.isNotBlank()) {
                history.add(ChatMessage(isUser = true, text = userText.trim()))
            }
            if (iraReply.isNotBlank()) {
                history.add(ChatMessage(isUser = false, text = iraReply.trim()))
            }
            val trimmed = history.takeLast(MAX_CHAT_HISTORY)
            prefs[Keys.CHAT_HISTORY_JSON] = serializeChatHistory(trimmed)
        }
    }

    suspend fun appendIraOnlyMessage(iraReply: String) {
        if (iraReply.isBlank()) return
        context.iraDataStore.edit { prefs ->
            val history = parseChatHistory(prefs[Keys.CHAT_HISTORY_JSON]).toMutableList()
            history.add(ChatMessage(isUser = false, text = iraReply.trim()))
            prefs[Keys.CHAT_HISTORY_JSON] = serializeChatHistory(history.takeLast(MAX_CHAT_HISTORY))
        }
    }

    suspend fun clearMemory() {
        context.iraDataStore.edit { prefs ->
            val currentMode = prefs[Keys.CHARACTER_MODE]
            prefs.clear()
            if (currentMode != null) {
                prefs[Keys.CHARACTER_MODE] = currentMode
            }
        }
    }

    private fun parseStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { idx ->
                array.optString(idx).takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun serializeStringList(items: List<String>): String {
        val array = JSONArray()
        items.forEach { array.put(it) }
        return array.toString()
    }

    private fun parseChatHistory(raw: String?): List<ChatMessage> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { idx ->
                val obj = array.optJSONObject(idx) ?: return@mapNotNull null
                val text = obj.optString("text")
                if (text.isBlank()) return@mapNotNull null
                ChatMessage(
                    isUser = obj.optBoolean("isUser", true),
                    text = text,
                    timestampMillis = obj.optLong("ts", System.currentTimeMillis())
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun serializeChatHistory(messages: List<ChatMessage>): String {
        val array = JSONArray()
        messages.forEach { msg ->
            array.put(
                JSONObject().apply {
                    put("isUser", msg.isUser)
                    put("text", msg.text)
                    put("ts", msg.timestampMillis)
                }
            )
        }
        return array.toString()
    }

    private fun parseYourWorldData(raw: String?): YourWorldData? {
        if (raw.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(raw)
            val dateIso = obj.optString("dateIso")
            if (dateIso.isBlank()) return null
            val picksArray = obj.optJSONArray("picks") ?: JSONArray()
            val picks = (0 until picksArray.length()).mapNotNull { idx ->
                val item = picksArray.optJSONObject(idx) ?: return@mapNotNull null
                YourWorldPick(
                    category = item.optString("category"),
                    title = item.optString("title"),
                    summary = item.optString("summary")
                )
            }
            val questionsArray = obj.optJSONArray("onboardingQuestions") ?: JSONArray()
            val questions = (0 until questionsArray.length()).mapNotNull { idx ->
                questionsArray.optString(idx).takeIf { it.isNotBlank() }
            }
            YourWorldData(
                dateIso = dateIso,
                picks = picks,
                todaySummary = obj.optString("todaySummary"),
                needsMoreInfo = obj.optBoolean("needsMoreInfo", false),
                onboardingQuestions = questions
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun serializeYourWorldData(data: YourWorldData): String {
        val picksArray = JSONArray().apply {
            data.picks.forEach { pick ->
                put(
                    JSONObject().apply {
                        put("category", pick.category)
                        put("title", pick.title)
                        put("summary", pick.summary)
                    }
                )
            }
        }
        val questionsArray = JSONArray().apply {
            data.onboardingQuestions.forEach { put(it) }
        }
        return JSONObject().apply {
            put("dateIso", data.dateIso)
            put("picks", picksArray)
            put("todaySummary", data.todaySummary)
            put("needsMoreInfo", data.needsMoreInfo)
            put("onboardingQuestions", questionsArray)
        }.toString()
    }

    companion object {
        const val MAX_CHAT_HISTORY = 20
        const val MAX_STORED_FACTS = 25
    }
}
