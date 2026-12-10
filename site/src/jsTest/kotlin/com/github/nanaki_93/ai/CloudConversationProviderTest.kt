package com.github.nanaki_93.ai

import com.github.nanaki_93.content.ContentCodec
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CloudConversationProviderTest {
    private fun lesson(): com.github.nanaki_93.content.Lesson {
        val fs = js("require('fs')")
        val path = js("require('path')")
        var root = js("process.cwd()") as String
        while (!(fs.existsSync(path.join(root, "PLAN.md")) as Boolean)) root = path.dirname(root) as String
        return ContentCodec.decodeLesson(
            fs.readFileSync(
                path.join(root, "site/src/jsMain/resources/public/content/lessons/confirm-meeting-time.json"),
                "utf8",
            ) as String,
        )
    }

    @Test
    fun validatesModelsAndEndpointsStrictly() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            cloudEndpointUrl(CloudAiVendor.GEMINI, "gemini-2.5-flash"),
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            cloudEndpointUrl(CloudAiVendor.OPENAI, "gpt-4o-mini"),
        )
        for (bad in listOf("", "../secret", "bad/model", "bad?key=1", "model with spaces")) {
            assertFailsWith<IllegalArgumentException> { validateCloudModelName(bad) }
        }
    }

    @Test
    fun buildsAndDecodesGeminiAndOpenAiPayloads() = runTest {
        val lesson = lesson()
        val geminiRaw = """{"candidates":[{"content":{"parts":[{"text":"{\"reply\":\"三時で大丈夫です。\",\"suggestion\":\"You can also add よろしくおねがいします.\"}"}]}}]}"""
        val geminiReply = decodeCloudModelReply(CloudAiVendor.GEMINI, geminiRaw)
        assertEquals("三時で大丈夫です。", geminiReply.reply)
        assertTrue(geminiReply.generated)

        val openAiRaw = """{"choices":[{"message":{"content":"{\"reply\":\"はい、三時ですね。\",\"suggestion\":\"Natural confirmation.\"}"}}]}"""
        val openAiReply = decodeCloudModelReply(CloudAiVendor.OPENAI, openAiRaw)
        assertEquals("はい、三時ですね。", openAiReply.reply)
        assertTrue(openAiReply.generated)

        assertFails { decodeCloudModelReply(CloudAiVendor.OPENAI, """{"choices":[{"message":{"content":"{\"reply\":\"\"}"}}]}""") }
        assertFails { decodeCloudModelReply(CloudAiVendor.GEMINI, """{"candidates":[{"content":{"parts":[{"text":"not json"}]}}]}""") }

        var capturedUrl = ""
        var capturedKey = ""
        val transport = object : CloudModelTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: String): String {
                capturedUrl = url
                capturedKey = headers["x-goog-api-key"].orEmpty()
                val parsed = Json.parseToJsonElement(body).jsonObject
                assertTrue(parsed["contents"]!!.jsonArray.isNotEmpty())
                assertTrue(parsed["systemInstruction"]!!.jsonObject.toString().contains(lesson.communicationGoal))
                return geminiRaw
            }
        }
        val provider = CloudAiConversationProvider(CloudAiVendor.GEMINI, "gemini-2.5-flash", "test-key", transport)
        val result = provider.reply(lesson, emptyList(), "三時でいいですか。")
        assertEquals("三時で大丈夫です。", result.reply)
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent", capturedUrl)
        assertEquals("test-key", capturedKey)
        assertFailsWith<IllegalArgumentException> {
            provider.reply(lesson, List(6) { ConversationTurn("a", "b") }, "next")
        }
    }

    @Test
    fun requestTimeoutCancelsCloudTransport() = runTest {
        var cancelled = false
        val transport = object : CloudModelTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: String): String {
                try {
                    delay(60_000)
                    return "{}"
                } finally {
                    cancelled = true
                }
            }
        }
        val provider = CloudAiConversationProvider(CloudAiVendor.OPENAI, "gpt-4o-mini", "test-key", transport)
        assertFailsWith<TimeoutCancellationException> {
            provider.reply(lesson(), emptyList(), "三時ですね。")
        }
        assertTrue(cancelled)
    }
}
