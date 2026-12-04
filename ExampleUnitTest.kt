package com.example

import com.example.ai.IraAiService
import com.example.model.CharacterMode
import com.example.voice.IraSpeechProsody
import com.example.voice.IraTranscriptUtils
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `google services json and generated values xml match application id and project`() {
        val gsFile = listOf(
            File("app/google-services.json"),
            File("google-services.json")
        ).first { it.exists() }
        val gsText = gsFile.readText()

        assertTrue(gsText.contains("\"project_id\": \"ira-454be\""))
        assertTrue(gsText.contains("\"package_name\": \"com.aistudio.iracompanion.kxvrpm\""))
        assertTrue(gsText.contains("\"mobilesdk_app_id\": \"1:497468511543:android:b2e92976000b662af576b2\""))

        val valuesFile = listOf(
            File("app/build/generated/res/processDebugGoogleServices/values/values.xml"),
            File("build/generated/res/processDebugGoogleServices/values/values.xml")
        ).firstOrNull { it.exists() }
        assertTrue("processDebugGoogleServices values.xml must be generated", valuesFile != null && valuesFile.exists())

        val valuesXml = valuesFile!!.readText()
        assertTrue(valuesXml.contains("name=\"google_app_id\""))
        assertTrue(valuesXml.contains("name=\"google_api_key\""))
        assertTrue(valuesXml.contains("name=\"project_id\""))
        assertTrue(valuesXml.contains(">ira-454be<"))
    }

    @Test
    fun `manifest declares IraApplication and required permissions`() {
        val manifest = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml")
        ).first { it.exists() }.readText()

        assertTrue(manifest.contains("android:name=\".IraApplication\""))
        assertTrue(manifest.contains("android.permission.INTERNET"))
        assertTrue(manifest.contains("android.permission.RECORD_AUDIO"))
    }

    @Test
    fun `transcript merge prevents duplicate segments and preserves continuous speech`() {
        assertEquals("नमस्ते इरा", IraTranscriptUtils.mergeSegment("", "नमस्ते इरा"))
        assertEquals("नमस्ते इरा", IraTranscriptUtils.mergeSegment("नमस्ते इरा", "नमस्ते इरा"))
        assertEquals(
            "आज मौसम कैसा है",
            IraTranscriptUtils.mergeSegment("आज मौसम", "आज मौसम कैसा है")
        )
        assertEquals(
            "आज काम बहुत था आराम करना है",
            IraTranscriptUtils.mergeSegment("आज काम बहुत था", "आराम करना है")
        )
        assertEquals(
            "hello ira how are you",
            IraTranscriptUtils.mergeSegment("hello ira how are you", "how are you")
        )
    }

    @Test
    fun `expressive speech prosody splits sentences keeps offsets accurate and detects language`() {
        val text = "नमस्ते! आज आप कैसे हैं? I am ready to help you."
        val chunks = IraSpeechProsody.buildExpressiveChunks(text)

        assertEquals(3, chunks.size)
        assertEquals("नमस्ते!", chunks[0].text)
        assertFalse(chunks[0].isEnglishOnly)
        assertTrue(chunks[0].pitch > 1.05f)

        assertEquals("आज आप कैसे हैं?", chunks[1].text)
        assertFalse(chunks[1].isEnglishOnly)
        assertEquals(250L, chunks[1].pauseAfterMs)

        assertEquals("I am ready to help you.", chunks[2].text)
        assertTrue(chunks[2].isEnglishOnly)

        chunks.forEach { chunk ->
            assertEquals(chunk.text, text.substring(chunk.startOffset, chunk.endOffset))
        }
    }

    @Test
    fun `cleanForSpeech strips markdown artifacts without breaking Hindi punctuation`() {
        val cleaned = IraAiService.cleanForSpeech("**नमस्ते!** आज #1 बात यह है, क्या आप ठीक हैं?")
        assertEquals("नमस्ते! आज 1 बात यह है, क्या आप ठीक हैं?", cleaned)
    }

    @Test
    fun `character modes resolve safely with default fallback`() {
        assertEquals(CharacterMode.DOST, CharacterMode.fromId(null))
        assertEquals(CharacterMode.DOST, CharacterMode.fromId("unknown"))
        assertEquals(CharacterMode.TEACHER, CharacterMode.fromId("teacher"))
        assertEquals(CharacterMode.ASSISTANT, CharacterMode.fromId("assistant"))
    }
}
