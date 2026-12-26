package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.ai.GeminiApiMode
import dev.xiaonuoboard.app.ai.GeminiConfig
import dev.xiaonuoboard.app.ai.GeminiException
import dev.xiaonuoboard.app.ai.GeminiImageClient
import dev.xiaonuoboard.app.ai.GeminiModels
import dev.xiaonuoboard.app.ai.InlineImage
import dev.xiaonuoboard.app.ai.PromptBuilder
import dev.xiaonuoboard.app.ai.PromptInterpreter
import dev.xiaonuoboard.app.ai.UnderstandingModels
import dev.xiaonuoboard.app.data.RefCharacter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.Base64

class GeminiImageClientTest {
    private lateinit var server: MockWebServer
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2, 3)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun imageResponse(bytes: ByteArray = png, text: String = "here you go") = MockResponse().setResponseCode(200).setBody(
        """{"candidates":[{"content":{"parts":[{"text":"$text"},{"inlineData":{"mimeType":"image/png","data":"${Base64.getEncoder().encodeToString(bytes)}"}}]}}]}""",
    )

    private fun textResponse(replyJson: String, thought: String = "internal reasoning") = MockResponse().setResponseCode(200).setBody(
        """{"candidates":[{"content":{"parts":[{"thought":true,"text":${JsonPrimitive(thought)}},{"text":${JsonPrimitive(replyJson)}}]}}]}""",
    )

    private fun client(model: String = GeminiModels.DEFAULT, base: String = server.url("/").toString()) =
        GeminiImageClient({ GeminiConfig(apiKey = "test-key", baseUrl = base, model = model) })

    @Test
    fun defaultModelIsNanoBanana21() {
        assertEquals("gemini-nano-banana-2.1", GeminiModels.DEFAULT)
        assertEquals("gemini-nano-banana-2.1", GeminiConfig(apiKey = "k").model)
        assertEquals(GeminiModels.DEFAULT, GeminiModels.OPTIONS.first().id)
        val ids = GeminiModels.OPTIONS.map { it.id }
        assertTrue(ids.containsAll(listOf("gemini-3-pro-image", "gemini-3.1-flash-lite-image")))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-nano-banana-2.1:generateContent",
            GeminiConfig(apiKey = "k").generateContentUrl(),
        )
    }

    @Test
    fun postsGenerateContentWithKeyHeaderModalitiesAndInlineImage() {
        server.enqueue(imageResponse())
        val result = client().generate("draw a cat", listOf(InlineImage("image/png", png)))
        assertArrayEquals(png, result.firstImage.bytes)
        assertEquals("here you go", result.text)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1beta/models/gemini-nano-banana-2.1:generateContent", req.path)
        assertEquals("test-key", req.getHeader("x-goog-api-key"))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        val modalities = body["generationConfig"]!!.jsonObject["responseModalities"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("IMAGE", "TEXT"), modalities)
        val parts = body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals(Base64.getEncoder().encodeToString(png), parts[0].jsonObject["inline_data"]!!.jsonObject["data"]!!.jsonPrimitive.content)
        assertEquals("draw a cat", parts[1].jsonObject["text"]!!.jsonPrimitive.content)
    }

    @Test
    fun customBaseUrlProxyAndModelAreHonoured() {
        server.enqueue(imageResponse())
        val base = server.url("/proxy/gemini/v1beta/").toString() // trailing /v1beta and slash are normalized
        client(model = "models/gemini-3-pro-image", base = base).generate("x")
        val req = server.takeRequest()
        assertEquals("/proxy/gemini/v1beta/models/gemini-3-pro-image:generateContent", req.path)
    }

    @Test
    fun blankBaseUrlFallsBackToDefault() {
        val cfg = GeminiConfig(apiKey = "k", baseUrl = "  ", model = " ")
        assertEquals(GeminiModels.DEFAULT_BASE_URL, cfg.normalizedBaseUrl)
        assertEquals(GeminiModels.DEFAULT, cfg.normalizedModel)
    }

    @Test
    fun httpErrorsSurfaceReadableMessages() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"code":403,"message":"API key not valid"}}"""))
        try {
            client().generate("x")
            fail("expected GeminiException")
        } catch (e: GeminiException) {
            assertEquals(403, e.httpCode)
            assertTrue(e.message!!.contains("API Key"))
            assertTrue(e.message!!.contains("API key not valid"))
        }
    }

    @Test
    fun textOnlyResponseHasNoImage() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"candidates":[{"content":{"parts":[{"text":"I cannot draw that"}]}}]}"""))
        val result = client().generate("x")
        try {
            result.firstImage
            fail("expected GeminiException")
        } catch (e: GeminiException) {
            assertTrue(e.message!!.contains("I cannot draw that"))
        }
    }

    @Test
    fun blockedPromptIsReported() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"promptFeedback":{"blockReason":"SAFETY"}}"""))
        try {
            client().generate("x"); fail()
        } catch (e: GeminiException) {
            assertTrue(e.message!!.contains("SAFETY"))
        }
    }

    @Test
    fun missingApiKeyFailsFastWithoutNetwork() {
        val c = GeminiImageClient({ GeminiConfig(apiKey = "", baseUrl = server.url("/").toString()) })
        try {
            c.generate("x"); fail()
        } catch (e: GeminiException) {
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun malformedJsonIsAnError() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html>proxy error</html>"))
        try {
            client().generate("x"); fail()
        } catch (e: GeminiException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }

    @Test
    fun connectivityTestHitsModelEndpoint() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"name":"models/gemini-nano-banana-2.1","displayName":"Nano Banana 2.1"}"""))
        val msg = client().testConnectivity()
        assertTrue(msg.contains("Nano Banana 2.1"))
        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/v1beta/models/gemini-nano-banana-2.1", req.path)
        assertEquals("test-key", req.getHeader("x-goog-api-key"))
    }

    @Test
    fun connectivityFailureOn404() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"model not found"}}"""))
        try {
            client().testConnectivity(); fail()
        } catch (e: GeminiException) {
            assertEquals(404, e.httpCode)
        }
    }

    @Test
    fun malformedBaseUrlBecomesGeminiExceptionNotCrash() {
        for (bad in listOf("generativelanguage.googleapis.com", "ht tp://bad host", "ftp://x")) {
            val c = GeminiImageClient({ GeminiConfig(apiKey = "k", baseUrl = bad) })
            try {
                c.generate("x"); fail("expected GeminiException for '$bad'")
            } catch (e: GeminiException) {
                assertTrue(e.message!!.contains("Base URL"))
            }
            try {
                c.testConnectivity(); fail()
            } catch (e: GeminiException) {
                assertTrue(e.message!!.contains("Base URL"))
            }
        }
    }

    @Test
    fun apiKeyWhitespaceAndNewlinesAreStripped() {
        server.enqueue(imageResponse())
        GeminiImageClient({ GeminiConfig(apiKey = " test-\nkey\r\n", baseUrl = server.url("/").toString()) }).generate("x")
        assertEquals("test-key", server.takeRequest().getHeader("x-goog-api-key"))
    }

    @Test
    fun nonAsciiApiKeyBecomesGeminiException() {
        val c = GeminiImageClient({ GeminiConfig(apiKey = "密钥", baseUrl = server.url("/").toString()) })
        try {
            c.generate("x"); fail()
        } catch (e: GeminiException) {
            assertTrue(e.message!!.contains("API Key"))
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun mimeWrappedBase64FromProxyDecodes() {
        val bytes = ByteArray(300) { it.toByte() }
        val wrapped = Base64.getMimeEncoder().encodeToString(bytes).replace("\r\n", "\\r\\n")
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"candidates":[{"content":{"parts":[{"inline_data":{"mime_type":"image/png","data":"$wrapped"}}]}}]}""",
            ),
        )
        assertArrayEquals(bytes, client().generate("x").firstImage.bytes)
    }

    @Test
    fun corruptBase64IsGeminiException() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"image/png","data":"@@@###"}}]}}]}""",
            ),
        )
        try {
            client().generate("x"); fail()
        } catch (e: GeminiException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }

    @Test
    fun promptsDemandClosedPureBlackLines() {
        val p = PromptBuilder.scene("A smiling sun.", referenceCount = 0, PromptBuilder.Difficulty.EASY)
        assertTrue(p.contains("closed contour"))
        assertTrue(p.contains("NO gray"))
        assertTrue(p.contains("12 to 24"))
    }

    @Test
    fun generateTextPostsAudioToTheUnderstandingModelAndSkipsThoughtParts() {
        val audio = byteArrayOf(0, 1, 2, 3, 4)
        server.enqueue(textResponse("""{"transcript":"hi","title":"Hi","subject":"A cat.","character_ids":[]}"""))

        val reply = client().generateText(
            model = "gemini-helium",
            prompt = "interpret this",
            inline = listOf(InlineImage("audio/mp4", audio)),
        )
        assertEquals("""{"transcript":"hi","title":"Hi","subject":"A cat.","character_ids":[]}""", reply)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1beta/models/gemini-helium:generateContent", req.path)
        assertEquals("test-key", req.getHeader("x-goog-api-key"))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        val genCfg = body["generationConfig"]!!.jsonObject
        assertEquals("application/json", genCfg["responseMimeType"]!!.jsonPrimitive.content)
        assertEquals("LOW", genCfg["thinkingConfig"]!!.jsonObject["thinkingLevel"]!!.jsonPrimitive.content)
        val parts = body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        val inline = parts[0].jsonObject["inline_data"]!!.jsonObject
        assertEquals("audio/mp4", inline["mime_type"]!!.jsonPrimitive.content)
        assertEquals(Base64.getEncoder().encodeToString(audio), inline["data"]!!.jsonPrimitive.content)
        assertEquals("interpret this", parts[1].jsonObject["text"]!!.jsonPrimitive.content)
    }

    @Test
    fun generateTextRetriesOnceWithoutThinkingLevelOnHttp400() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"thinkingConfig unsupported"}}"""))
        server.enqueue(textResponse("""{"ok":true}"""))

        val reply = client().generateText(model = "gemini-helium", prompt = "hello")
        assertEquals("""{"ok":true}""", reply)
        assertEquals(2, server.requestCount)

        val firstBody = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("LOW", firstBody["generationConfig"]!!.jsonObject["thinkingConfig"]!!.jsonObject["thinkingLevel"]!!.jsonPrimitive.content)

        val secondBody = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(null, secondBody["generationConfig"]!!.jsonObject["thinkingConfig"])
    }

    @Test
    fun understandingModelsAndReferencePrompts() {
        assertEquals("gemini-3.1-flash-lite", UnderstandingModels.DEFAULT)
        assertEquals(listOf("gemini-3.1-flash-lite", "gemini-helium"), UnderstandingModels.OPTIONS.map { it.id })
        assertEquals(null, UnderstandingModels.thinkingLevelFor("gemini-3.1-flash-lite"))
        assertEquals("LOW", UnderstandingModels.thinkingLevelFor("models/gemini-helium"))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-helium:generateContent",
            GeminiConfig(apiKey = "k").generateContentUrl("models/gemini-helium"),
        )

        val noRef = PromptBuilder.scene("A smiling sun.", referenceCount = 0, PromptBuilder.Difficulty.EASY)
        assertTrue(noRef.contains("NO gray"))
        assertTrue(!noRef.contains("attached reference image"))

        val withRef = PromptBuilder.scene("Two friends.", referenceCount = 2, PromptBuilder.Difficulty.STANDARD)
        assertTrue(withRef.contains("attached reference image(s)"))
        assertTrue(withRef.contains("20 to 40"))
        assertTrue(withRef.contains("reference image 1 to 2"))
        assertTrue(withRef.contains("closed contour"))
        val oneRef = PromptBuilder.scene("One friend.", referenceCount = 1, PromptBuilder.Difficulty.EASY)
        assertTrue(oneRef.contains("(reference image 1)"))

        assertEquals(PromptBuilder.COLORIZE, PromptBuilder.colorize(0))
        assertTrue(PromptBuilder.colorize(2).contains("EXACT character colors"))
        assertTrue(PromptBuilder.colorize(2).contains("2 attached image(s)"))
    }

    @Test
    fun interpretSendsTheInstructionAndParsesTheReply() {
        val audio = byteArrayOf(9, 8, 7)
        val chars = listOf(RefCharacter("c1", "艾莎", 10L), RefCharacter("c2", "安娜", 20L))
        server.enqueue(
            textResponse("""{"transcript":"艾莎在雪里","title":"雪中艾莎","subject":"{C1} waves in snow.","character_ids":["c1"]}"""),
        )

        val parsed = PromptInterpreter.interpret(
            client = client(),
            model = UnderstandingModels.DEFAULT,
            characters = chars,
            selectedIds = listOf("c2"),
            audio = InlineImage("audio/mp4", audio),
        )
        assertEquals("艾莎在雪里", parsed.transcript)
        assertEquals("雪中艾莎", parsed.title)
        assertEquals(listOf("c1", "c2"), parsed.characterIds)
        assertEquals("{C1} waves in snow. Also include {C2}.", parsed.subject)

        val req = server.takeRequest()
        assertEquals("/v1beta/models/gemini-3.1-flash-lite:generateContent", req.path)
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals(null, body["generationConfig"]!!.jsonObject["thinkingConfig"])
        val parts = body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals("audio/mp4", parts[0].jsonObject["inline_data"]!!.jsonObject["mime_type"]!!.jsonPrimitive.content)
        val sentPrompt = parts[1].jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(sentPrompt.contains("c1: 艾莎"))
        assertTrue(sentPrompt.contains("Pre-selected character ids: c2"))
    }

    private fun emptyReply(finishReason: String? = null, finishMessage: String? = null): MockResponse {
        val extra = listOfNotNull(
            finishReason?.let { "\"finishReason\":${JsonPrimitive(it)}" },
            finishMessage?.let { "\"finishMessage\":${JsonPrimitive(it)}" },
        ).joinToString(",")
        val sep = if (extra.isEmpty()) "" else ","
        return MockResponse().setResponseCode(200).setBody("""{"candidates":[{"content":{"role":"model"}$sep$extra,"index":0}]}""")
    }

    @Test
    fun emptyReplySaysWhyTheModelStopped() {
        server.enqueue(emptyReply("IMAGE_OTHER", "Unable to show the generated image."))
        val result = client().generate("x")
        assertEquals("IMAGE_OTHER", result.finishReason)
        assertTrue(!result.blockedByPolicy)
        try {
            result.firstImage; fail("expected GeminiException")
        } catch (e: GeminiException) {
            assertTrue(e.message!!.contains("IMAGE_OTHER"))
            assertTrue(e.message!!.contains("Unable to show the generated image."))
        }
    }

    @Test
    fun emptyReplyWithoutReasonHasNoDanglingSeparator() {
        server.enqueue(emptyReply())
        val message = client().generate("x").noImageMessage()
        assertTrue(message, message.trimEnd().endsWith("?"))
    }

    @Test
    fun policyBlockIsReportedAndNotRetried() {
        server.enqueue(emptyReply("IMAGE_SAFETY"))
        try {
            client().generateImage("x"); fail("expected GeminiException")
        } catch (e: GeminiException) {
            assertTrue(e.message!!.contains("IMAGE_SAFETY"))
        }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun emptyReplyIsRetriedOnce() {
        server.enqueue(emptyReply("NO_IMAGE"))
        server.enqueue(imageResponse())
        assertArrayEquals(png, client().generateImage("x").bytes)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun secondEmptyReplyFailsWithTheReason() {
        server.enqueue(emptyReply("NO_IMAGE"))
        server.enqueue(emptyReply("NO_IMAGE"))
        try {
            client().generateImage("x"); fail("expected GeminiException")
        } catch (e: GeminiException) {
            assertTrue(e.message!!.contains("NO_IMAGE"))
        }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun imageRequestSetsStandardSafetyOffByDefault() {
        val body = Json.parseToJsonElement(client().buildRequestBody("draw", emptyList())).jsonObject
        val safety = body["safetySettings"]!!.jsonArray
        assertEquals(5, safety.size)
        for (item in safety) {
            assertEquals("OFF", item.jsonObject["threshold"]!!.jsonPrimitive.content)
        }
        val imageCfg = body["generationConfig"]!!.jsonObject["imageConfig"]!!.jsonObject
        assertEquals("3:4", imageCfg["aspectRatio"]!!.jsonPrimitive.content)
        assertEquals(null, imageCfg["personGeneration"])
        assertEquals(null, imageCfg["prominentPeople"])
    }

    @Test
    fun generateFallsBackSafetyProfileOnHttp400() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"Invalid threshold \"OFF\""}}"""))
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"safetySettings unsupported"}}"""))
        server.enqueue(imageResponse())
        server.enqueue(imageResponse())

        val c = client()
        assertArrayEquals(png, c.generate("x").firstImage.bytes)
        assertEquals(3, server.requestCount)

        val body1 = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(5, body1["safetySettings"]!!.jsonArray.size)
        assertEquals("OFF", body1["safetySettings"]!!.jsonArray[0].jsonObject["threshold"]!!.jsonPrimitive.content)

        val body2 = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(5, body2["safetySettings"]!!.jsonArray.size)
        assertEquals("BLOCK_NONE", body2["safetySettings"]!!.jsonArray[0].jsonObject["threshold"]!!.jsonPrimitive.content)

        val body3 = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(null, body3["safetySettings"])

        // Second call uses the cached NONE profile directly (no wasted 400 round trips).
        assertArrayEquals(png, c.generate("y").firstImage.bytes)
        assertEquals(4, server.requestCount)
        val body4 = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(null, body4["safetySettings"])
    }

    @Test
    fun generateDoesNotFallbackSafetyProfileOnHttp403() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"code":403,"message":"Forbidden"}}"""))
        try {
            client().generate("x")
            fail("expected GeminiException")
        } catch (e: GeminiException) {
            assertEquals(403, e.httpCode)
        }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun vertexAiConfigUrlsAndDefaults() {
        val defaultCfg = GeminiConfig(apiKey = "k", apiMode = GeminiApiMode.VERTEX_AI)
        assertEquals(GeminiModels.DEFAULT_VERTEX_BASE_URL, defaultCfg.normalizedBaseUrl)
        assertEquals(
            "https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-nano-banana-2.1:generateContent",
            defaultCfg.generateContentUrl(),
        )
        assertEquals(
            "https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-nano-banana-2.1:countTokens",
            defaultCfg.countTokensUrl(),
        )

        val proxyTrailingV1 = GeminiConfig(
            apiKey = "k",
            baseUrl = "https://proxy.example.com/v1/",
            model = "models/gemini-3-pro-image",
            apiMode = GeminiApiMode.VERTEX_AI,
        )
        assertEquals(
            "https://proxy.example.com/v1/publishers/google/models/gemini-3-pro-image:generateContent",
            proxyTrailingV1.generateContentUrl(),
        )
        assertEquals(
            "https://proxy.example.com/v1/publishers/google/models/gemini-3-pro-image:countTokens",
            proxyTrailingV1.countTokensUrl(),
        )

        val projectLoc = GeminiConfig(
            apiKey = "k",
            baseUrl = "https://proxy.example.com/v1/projects/p1/locations/us-central1/",
            model = "gemini-nano-banana-2.1",
            apiMode = GeminiApiMode.VERTEX_AI,
        )
        assertEquals(
            "https://proxy.example.com/v1/projects/p1/locations/us-central1/publishers/google/models/gemini-nano-banana-2.1:generateContent",
            projectLoc.generateContentUrl(),
        )

        val blankBase = GeminiConfig(apiKey = "k", baseUrl = "  ", apiMode = GeminiApiMode.VERTEX_AI)
        assertEquals(GeminiModels.DEFAULT_VERTEX_BASE_URL, blankBase.normalizedBaseUrl)
    }

    @Test
    fun vertexAiGenerateSendsFullSafetyImageConfigAndCamelCaseInlineData() {
        server.enqueue(imageResponse())
        val vc = GeminiImageClient({
            GeminiConfig(apiKey = "v-key", baseUrl = server.url("/").toString(), apiMode = GeminiApiMode.VERTEX_AI)
        })
        val result = vc.generate("draw elsa", listOf(InlineImage("image/jpeg", png)))
        assertArrayEquals(png, result.firstImage.bytes)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1/publishers/google/models/gemini-nano-banana-2.1:generateContent", req.path)
        assertEquals("v-key", req.getHeader("x-goog-api-key"))

        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        val parts = body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        val inline = parts[0].jsonObject["inlineData"]!!.jsonObject
        assertEquals("image/jpeg", inline["mimeType"]!!.jsonPrimitive.content)
        assertEquals(Base64.getEncoder().encodeToString(png), inline["data"]!!.jsonPrimitive.content)
        assertEquals(null, parts[0].jsonObject["inline_data"])

        val safety = body["safetySettings"]!!.jsonArray
        assertEquals(10, safety.size)
        for (item in safety) {
            assertEquals("OFF", item.jsonObject["threshold"]!!.jsonPrimitive.content)
        }
        val imageCfg = body["generationConfig"]!!.jsonObject["imageConfig"]!!.jsonObject
        assertEquals("3:4", imageCfg["aspectRatio"]!!.jsonPrimitive.content)
        assertEquals("ALLOW_ALL", imageCfg["personGeneration"]!!.jsonPrimitive.content)
        assertEquals("ALLOW_PROMINENT_PEOPLE", imageCfg["prominentPeople"]!!.jsonPrimitive.content)
    }

    @Test
    fun vertexAiGenerateFallsBackFromVertexFullOnHttp400() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"personGeneration unsupported"}}"""))
        server.enqueue(imageResponse())
        server.enqueue(imageResponse())

        val vc = GeminiImageClient({
            GeminiConfig(apiKey = "v-key", baseUrl = server.url("/").toString(), apiMode = GeminiApiMode.VERTEX_AI)
        })
        assertArrayEquals(png, vc.generate("x").firstImage.bytes)
        assertEquals(2, server.requestCount)

        val body1 = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(10, body1["safetySettings"]!!.jsonArray.size)
        assertEquals("ALLOW_ALL", body1["generationConfig"]!!.jsonObject["imageConfig"]!!.jsonObject["personGeneration"]!!.jsonPrimitive.content)

        val body2 = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(5, body2["safetySettings"]!!.jsonArray.size)
        assertEquals(null, body2["generationConfig"]!!.jsonObject["imageConfig"]!!.jsonObject["personGeneration"])
        assertEquals(null, body2["generationConfig"]!!.jsonObject["imageConfig"]!!.jsonObject["prominentPeople"])

        // Cached per (host, apiMode, model): next call starts straight at OFF.
        assertArrayEquals(png, vc.generate("y").firstImage.bytes)
        assertEquals(3, server.requestCount)
        val body3 = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(5, body3["safetySettings"]!!.jsonArray.size)
    }

    @Test
    fun vertexAiGenerateTextUsesVertexEndpointAndCamelCaseInlineData() {
        val audio = byteArrayOf(5, 6, 7, 8)
        server.enqueue(textResponse("""{"ok":true}"""))
        val vc = GeminiImageClient({
            GeminiConfig(apiKey = "v-key", baseUrl = server.url("/").toString(), apiMode = GeminiApiMode.VERTEX_AI)
        })
        assertEquals("""{"ok":true}""", vc.generateText("gemini-3.1-flash-lite", "hi", listOf(InlineImage("audio/mp4", audio))))

        val req = server.takeRequest()
        assertEquals("/v1/publishers/google/models/gemini-3.1-flash-lite:generateContent", req.path)
        val parts = Json.parseToJsonElement(req.body.readUtf8()).jsonObject["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        val inline = parts[0].jsonObject["inlineData"]!!.jsonObject
        assertEquals("audio/mp4", inline["mimeType"]!!.jsonPrimitive.content)
        assertEquals(null, parts[0].jsonObject["inline_data"])
    }

    @Test
    fun vertexAiConnectivityTestPostsCountTokens() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"totalTokens":1}"""))
        val vc = GeminiImageClient({
            GeminiConfig(apiKey = "v-key", baseUrl = server.url("/").toString(), apiMode = GeminiApiMode.VERTEX_AI)
        })
        val msg = vc.testConnectivity()
        assertTrue(msg.contains("gemini-nano-banana-2.1"))

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1/publishers/google/models/gemini-nano-banana-2.1:countTokens", req.path)
        assertEquals("v-key", req.getHeader("x-goog-api-key"))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("ping", body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content)
    }

    @Test
    fun multiCharacterPromptsEnforceSeparationAndNeverSayOneHugeCharacter() {
        val multiEasy = PromptBuilder.scene("Two friends dancing.", referenceCount = 2, PromptBuilder.Difficulty.EASY)
        assertTrue(!multiEasy.contains("ONE huge"))
        assertTrue(multiEasy.contains("SEPARATE, DISTINCT"))
        assertTrue(multiEasy.contains("NEVER merge"))
        assertTrue(multiEasy.contains("20 to 36"))
        assertTrue(multiEasy.contains("Character 1 ONLY from reference image 1"))

        val noRefEasy = PromptBuilder.scene("A smiling sun.", referenceCount = 0, PromptBuilder.Difficulty.EASY)
        assertTrue(!noRefEasy.contains("ONE huge"))

        val colorMulti = PromptBuilder.colorize(2)
        assertTrue(colorMulti.contains("NEVER swap or blend colors"))
    }

    @Test
    fun buildRequestBodyInterleavesOptionalImageLabels() {
        val labeled = listOf(
            InlineImage("image/jpeg", png, label = "Reference image 1 (Character 1):"),
            InlineImage("image/jpeg", png, label = "Reference image 2 (Character 2):"),
        )
        val body = Json.parseToJsonElement(client().buildRequestBody("draw both", labeled)).jsonObject
        val parts = body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals(5, parts.size)
        assertEquals("Reference image 1 (Character 1):", parts[0].jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("image/jpeg", parts[1].jsonObject["inline_data"]!!.jsonObject["mime_type"]!!.jsonPrimitive.content)
        assertEquals("Reference image 2 (Character 2):", parts[2].jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("image/jpeg", parts[3].jsonObject["inline_data"]!!.jsonObject["mime_type"]!!.jsonPrimitive.content)
        assertEquals("draw both", parts[4].jsonObject["text"]!!.jsonPrimitive.content)

        val unlabeled = listOf(InlineImage("image/png", png))
        val plainBody = Json.parseToJsonElement(client().buildRequestBody("draw one", unlabeled)).jsonObject
        val plainParts = plainBody["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals(2, plainParts.size)
        assertEquals("image/png", plainParts[0].jsonObject["inline_data"]!!.jsonObject["mime_type"]!!.jsonPrimitive.content)
        assertEquals("draw one", plainParts[1].jsonObject["text"]!!.jsonPrimitive.content)
    }
}
