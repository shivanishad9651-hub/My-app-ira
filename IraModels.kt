package com.example.model

enum class IraAnimState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

enum class CharacterMode(
    val id: String,
    val displayTitle: String,
    val shortBadge: String
) {
    DOST(id = "dost", displayTitle = "दोस्त (Dost)", shortBadge = "Dost"),
    TEACHER(id = "teacher", displayTitle = "टीचर (Teacher)", shortBadge = "Teacher"),
    ASSISTANT(id = "assistant", displayTitle = "असिस्टेंट (Assistant)", shortBadge = "Assistant");

    companion object {
        fun fromId(id: String?): CharacterMode =
            entries.firstOrNull { it.id == id } ?: DOST
    }
}

enum class ActiveOrb {
    MEMORY,
    SKILLS,
    CHARACTER
}

data class ChatMessage(
    val isUser: Boolean,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class YourWorldPick(
    val category: String,
    val title: String,
    val summary: String
)

data class YourWorldData(
    val dateIso: String,
    val picks: List<YourWorldPick>,
    val todaySummary: String,
    val needsMoreInfo: Boolean = false,
    val onboardingQuestions: List<String> = emptyList()
)

data class IraMemorySnapshot(
    val userName: String = "",
    val facts: List<String> = emptyList(),
    val characterMode: CharacterMode = CharacterMode.DOST,
    val lastGreetingDate: String = "",
    val yourWorldData: YourWorldData? = null,
    val chatHistory: List<ChatMessage> = emptyList()
)
