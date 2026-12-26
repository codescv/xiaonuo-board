package dev.xiaonuoboard.app.ai

import dev.xiaonuoboard.app.data.DiagnosticLogRedactor
import dev.xiaonuoboard.app.eink.DiagLog
import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppStrings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Selectable image models (Parent Settings). The first entry is the default. */
object GeminiModels {
    const val DEFAULT = "gemini-nano-banana-2.1"
    const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
    const val DEFAULT_VERTEX_BASE_URL = "https://aiplatform.googleapis.com"

    data class Option(val id: String, val baseLabel: String, val isDefault: Boolean = false) {
        fun label(strings: AppStrings = AppI18n.strings()): String =
            if (isDefault) baseLabel + strings.geminiDefaultSuffix else baseLabel
    }

    val OPTIONS = listOf(
        Option(DEFAULT, "Nano Banana 2.1", isDefault = true),
        Option("gemini-3-pro-image", "Nano Banana Pro"),
        Option("gemini-3.1-flash-lite-image", "Nano Banana 2 Lite"),
    )
}

/** Selectable text/audio understanding models (Parent Settings). Shares API key and base URL with [GeminiModels]. */
object UnderstandingModels {
    const val DEFAULT = "gemini-3.1-flash-lite"

    data class Option(
        val id: String,
        val label: String,
        val thinkingLevel: String? = null,
    )

    val OPTIONS = listOf(
        Option(DEFAULT, "Gemini 3.1 Flash Lite"),
        Option("gemini-helium", "Gemini Helium · Low", thinkingLevel = "LOW"),
    )

    fun thinkingLevelFor(model: String): String? {
        val normalized = model.trim().removePrefix("models/")
        return OPTIONS.firstOrNull { it.id == normalized }?.thinkingLevel
    }
}

enum class GeminiApiMode { GEMINI_API, VERTEX_AI }

data class GeminiConfig(
    val apiKey: String,
    val baseUrl: String = GeminiModels.DEFAULT_BASE_URL,
    val model: String = GeminiModels.DEFAULT,
    val apiMode: GeminiApiMode = GeminiApiMode.GEMINI_API,
) {
    /** Normalized base URL: blank → default for [apiMode], trailing slashes and version suffixes removed (preserving project/location paths). */
    val normalizedBaseUrl: String
        get() {
            var b = baseUrl.trim().trimEnd('/')
            if (b.isBlank() || (apiMode == GeminiApiMode.VERTEX_AI && b.equals(GeminiModels.DEFAULT_BASE_URL, ignoreCase = true))) {
                b = if (apiMode == GeminiApiMode.VERTEX_AI) GeminiModels.DEFAULT_VERTEX_BASE_URL else GeminiModels.DEFAULT_BASE_URL
            }
            if (apiMode == GeminiApiMode.VERTEX_AI && b.endsWith("/publishers/google")) {
                b = b.removeSuffix("/publishers/google")
            }
            if (!VERTEX_PROJECT_LOCATION_REGEX.containsMatchIn(b)) {
                b = when {
                    b.endsWith("/v1beta1") -> b.removeSuffix("/v1beta1")
                    b.endsWith("/v1beta") -> b.removeSuffix("/v1beta")
                    apiMode == GeminiApiMode.VERTEX_AI && b.endsWith("/v1") -> b.removeSuffix("/v1")
                    else -> b
                }
            }
            return b
        }

    val normalizedModel: String get() = model.trim().removePrefix("models/").ifBlank { GeminiModels.DEFAULT }

    fun modelResourceUrl(modelId: String = normalizedModel): String {
        val normalized = modelId.trim().removePrefix("models/").ifBlank { normalizedModel }
        return when (apiMode) {
            GeminiApiMode.GEMINI_API -> "$normalizedBaseUrl/v1beta/models/$normalized"
            GeminiApiMode.VERTEX_AI -> {
                if (VERTEX_PROJECT_LOCATION_REGEX.containsMatchIn(normalizedBaseUrl)) {
                    "$normalizedBaseUrl/publishers/google/models/$normalized"
                } else {
                    "$normalizedBaseUrl/v1/publishers/google/models/$normalized"
                }
            }
        }
    }

    fun generateContentUrl(): String = generateContentUrl(normalizedModel)

    fun generateContentUrl(modelId: String): String = "${modelResourceUrl(modelId)}:generateContent"

    fun countTokensUrl(modelId: String = normalizedModel): String = "${modelResourceUrl(modelId)}:countTokens"

    companion object {
        private val VERTEX_PROJECT_LOCATION_REGEX = Regex("/v1(?:beta1)?/projects/[^/]+/locations/[^/]+$")
    }
}

class GeminiException(message: String, val httpCode: Int = 0, cause: Throwable? = null) : IOException(message, cause)

/** One inline media blob (image or audio) passed to / returned from the model, with an optional text label placed directly before it. */
class InlineImage(val mimeType: String, val bytes: ByteArray, val label: String? = null)

data class GeminiResult(
    val images: List<InlineImage>,
    val text: String,
    /** Why the model stopped (`STOP`, `IMAGE_SAFETY`, `NO_IMAGE` …); blank when the reply does not say. */
    val finishReason: String = "",
    /** The model's own explanation of [finishReason], when it gives one. */
    val finishMessage: String = "",
) {
    /** The model declined on policy grounds: sending the same request again is pointless. */
    val blockedByPolicy: Boolean get() = finishReason.uppercase() in POLICY_FINISH_REASONS

    val firstImage: InlineImage
        get() = images.firstOrNull() ?: throw GeminiException(noImageMessage())

    /** What to tell the user when the reply has no picture: the model's text, else why it stopped. */
    fun noImageMessage(s: AppStrings = AppI18n.strings()): String {
        val reason = finishReason.takeUnless { it.isBlank() || it.equals("STOP", ignoreCase = true) }
        val message = finishMessage.trim().take(200).ifEmpty { null }
        if (blockedByPolicy) return s.geminiSafetyBlocked(listOfNotNull(reason, message).joinToString(" · "))
        val detail = listOfNotNull(text.trim().take(200).ifEmpty { null }, reason, message).joinToString(" · ")
        return s.geminiNoImageReturned(detail.ifEmpty { "?" })
    }

    private companion object {
        val POLICY_FINISH_REASONS = setOf(
            "SAFETY", "IMAGE_SAFETY", "PROHIBITED_CONTENT", "IMAGE_PROHIBITED_CONTENT",
            "RECITATION", "IMAGE_RECITATION", "BLOCKLIST", "SPII",
        )
    }
}

/** Safety payload levels for image requests; falls back on HTTP 400 and caches per (host, mode, model). */
enum class ImageSafetyProfile {
    /** Vertex AI full profile: 10 safety categories set to OFF + personGeneration + prominentPeople. */
    VERTEX_FULL,
    /** 5 standard v1beta safety categories set to OFF. */
    OFF,
    /** 5 standard v1beta safety categories set to BLOCK_NONE. */
    BLOCK_NONE,
    /** Minimal payload: no safetySettings. */
    NONE,
}

/**
 * Minimal direct-HTTP Gemini image client supporting both Gemini API (`v1beta`) and Vertex AI (`v1`)
 * with header `x-goog-api-key` and `generationConfig.responseModalities = ["IMAGE","TEXT"]`.
 * Works with custom reverse proxies.
 */
class GeminiImageClient(
    private val configProvider: () -> GeminiConfig,
    private val http: OkHttpClient = defaultHttp(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val acceptedSafety = ConcurrentHashMap<String, ImageSafetyProfile>()

    fun buildRequestBody(
        prompt: String,
        images: List<InlineImage>,
        aspectRatio: String? = "3:4",
        safetyProfile: ImageSafetyProfile = ImageSafetyProfile.OFF,
        apiMode: GeminiApiMode = GeminiApiMode.GEMINI_API,
    ): String {
        val inlineKey = if (apiMode == GeminiApiMode.VERTEX_AI) "inlineData" else "inline_data"
        val mimeKey = if (apiMode == GeminiApiMode.VERTEX_AI) "mimeType" else "mime_type"
        val body = buildJsonObject {
            putJsonArray("contents") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        for (img in images) {
                            if (!img.label.isNullOrBlank()) {
                                add(buildJsonObject { put("text", img.label) })
                            }
                            add(buildJsonObject {
                                putJsonObject(inlineKey) {
                                    put(mimeKey, img.mimeType)
                                    put("data", Base64.getEncoder().encodeToString(img.bytes))
                                }
                            })
                        }
                        add(buildJsonObject { put("text", prompt) })
                    }
                })
            }
            val (categories, threshold) = when (safetyProfile) {
                ImageSafetyProfile.VERTEX_FULL -> SAFETY_CATEGORIES_VERTEX to "OFF"
                ImageSafetyProfile.OFF -> SAFETY_CATEGORIES to "OFF"
                ImageSafetyProfile.BLOCK_NONE -> SAFETY_CATEGORIES to "BLOCK_NONE"
                ImageSafetyProfile.NONE -> emptyList<String>() to null
            }
            if (threshold != null) {
                putJsonArray("safetySettings") {
                    for (cat in categories) {
                        add(buildJsonObject {
                            put("category", cat)
                            put("threshold", threshold)
                        })
                    }
                }
            }
            putJsonObject("generationConfig") {
                put("responseModalities", buildJsonArray { add(JsonPrimitive("IMAGE")); add(JsonPrimitive("TEXT")) })
                if (aspectRatio != null || safetyProfile == ImageSafetyProfile.VERTEX_FULL) {
                    putJsonObject("imageConfig") {
                        if (aspectRatio != null) put("aspectRatio", aspectRatio)
                        if (safetyProfile == ImageSafetyProfile.VERTEX_FULL) {
                            put("personGeneration", "ALLOW_ALL")
                            put("prominentPeople", "ALLOW_PROMINENT_PEOPLE")
                        }
                    }
                }
            }
        }
        return body.toString()
    }

    fun buildTextRequestBody(
        prompt: String,
        inline: List<InlineImage> = emptyList(),
        jsonOutput: Boolean = true,
        thinkingLevel: String? = null,
        apiMode: GeminiApiMode = GeminiApiMode.GEMINI_API,
    ): String {
        val inlineKey = if (apiMode == GeminiApiMode.VERTEX_AI) "inlineData" else "inline_data"
        val mimeKey = if (apiMode == GeminiApiMode.VERTEX_AI) "mimeType" else "mime_type"
        val body = buildJsonObject {
            putJsonArray("contents") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        for (media in inline) {
                            add(buildJsonObject {
                                putJsonObject(inlineKey) {
                                    put(mimeKey, media.mimeType)
                                    put("data", Base64.getEncoder().encodeToString(media.bytes))
                                }
                            })
                        }
                        add(buildJsonObject { put("text", prompt) })
                    }
                })
            }
            if (jsonOutput || thinkingLevel != null) {
                putJsonObject("generationConfig") {
                    if (jsonOutput) put("responseMimeType", "application/json")
                    if (thinkingLevel != null) {
                        putJsonObject("thinkingConfig") {
                            put("thinkingLevel", thinkingLevel)
                        }
                    }
                }
            }
        }
        return body.toString()
    }

    /**
     * Synchronous text/audio understanding call against [model] (shares key and base URL with [generate]).
     * Retries once without `thinkingConfig` when a proxy or model rejects it with HTTP 400.
     */
    fun generateText(
        model: String,
        prompt: String,
        inline: List<InlineImage> = emptyList(),
        jsonOutput: Boolean = true,
        thinkingLevel: String? = UnderstandingModels.thinkingLevelFor(model),
    ): String {
        val s = AppI18n.strings()
        val cfg = configProvider()
        val normalizedModel = model.trim().removePrefix("models/").ifBlank { UnderstandingModels.DEFAULT }
        val host = sanitizedHost(cfg.normalizedBaseUrl)
        if (cfg.apiKey.isBlank()) {
            DiagLog.log(DiagLog.AI) { "text err model=$normalizedModel reason=missing_api_key" }
            throw GeminiException(s.geminiMissingApiKeySettings)
        }
        val url = cfg.generateContentUrl(normalizedModel)
        var level = thinkingLevel
        for (attempt in 0..1) {
            val started = System.nanoTime()
            DiagLog.log(DiagLog.AI) {
                "text start mode=${cfg.apiMode.name} model=$normalizedModel host=$host inputs=${inline.size} json=$jsonOutput thinking=${level ?: "none"} attempt=${attempt + 1}"
            }
            val request = try {
                buildRequest(cfg, url, s) {
                    post(buildTextRequestBody(prompt, inline, jsonOutput, level, cfg.apiMode).toRequestBody(JSON_MEDIA))
                }
            } catch (e: GeminiException) {
                DiagLog.log(DiagLog.AI) { "text build_err model=$normalizedModel err=${safeDiagError(e.message)}" }
                throw e
            }
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                DiagLog.log(DiagLog.AI) {
                    "text net_err model=$normalizedModel dur=${DiagLog.ms(System.nanoTime() - started)}ms err=${safeDiagError(e.message)}"
                }
                throw GeminiException(s.geminiNetworkFailed(e.message), cause = e)
            }
            val textResult = response.use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (resp.code == 400 && level != null && attempt == 0) {
                        DiagLog.log(DiagLog.AI) {
                            "text retry_no_thinking model=$normalizedModel code=400 dur=${DiagLog.ms(System.nanoTime() - started)}ms"
                        }
                        level = null
                        return@use null
                    }
                    DiagLog.log(DiagLog.AI) {
                        "text http_err model=$normalizedModel code=${resp.code} dur=${DiagLog.ms(System.nanoTime() - started)}ms"
                    }
                    throw GeminiException(errorMessage(resp.code, text, s), resp.code)
                }
                val result = try {
                    parseResponse(text, s)
                } catch (e: GeminiException) {
                    DiagLog.log(DiagLog.AI) {
                        "text parse_err model=$normalizedModel dur=${DiagLog.ms(System.nanoTime() - started)}ms err=${safeDiagError(e.message)}"
                    }
                    throw e
                }
                val out = result.text.trim()
                if (out.isEmpty()) {
                    DiagLog.log(DiagLog.AI) {
                        "text empty model=$normalizedModel dur=${DiagLog.ms(System.nanoTime() - started)}ms"
                    }
                    throw GeminiException(s.geminiParseFailed)
                }
                DiagLog.log(DiagLog.AI) {
                    "text ok model=$normalizedModel textLen=${out.length} dur=${DiagLog.ms(System.nanoTime() - started)}ms"
                }
                out
            }
            if (textResult != null) return textResult
        }
        throw GeminiException(s.geminiParseFailed)
    }

    /** Synchronous call; run on a background dispatcher. Falls back on HTTP 400 if a proxy rejects extended safety/imageConfig fields. */
    fun generate(prompt: String, images: List<InlineImage> = emptyList(), aspectRatio: String? = "3:4"): GeminiResult {
        val s = AppI18n.strings()
        val cfg = configProvider()
        val model = cfg.normalizedModel
        val host = sanitizedHost(cfg.normalizedBaseUrl)
        if (cfg.apiKey.isBlank()) {
            DiagLog.log(DiagLog.AI) { "generate err model=$model reason=missing_api_key" }
            throw GeminiException(s.geminiMissingApiKeySettings)
        }
        val profiles = when (cfg.apiMode) {
            GeminiApiMode.VERTEX_AI -> listOf(
                ImageSafetyProfile.VERTEX_FULL,
                ImageSafetyProfile.OFF,
                ImageSafetyProfile.BLOCK_NONE,
                ImageSafetyProfile.NONE,
            )
            GeminiApiMode.GEMINI_API -> listOf(
                ImageSafetyProfile.OFF,
                ImageSafetyProfile.BLOCK_NONE,
                ImageSafetyProfile.NONE,
            )
        }
        val cacheKey = "$host|${cfg.apiMode.name}|$model"
        val startIdx = profiles.indexOf(acceptedSafety[cacheKey]).coerceAtLeast(0)
        for (i in startIdx until profiles.size) {
            val profile = profiles[i]
            val started = System.nanoTime()
            DiagLog.log(DiagLog.AI) {
                "generate start mode=${cfg.apiMode.name} model=$model host=$host inputs=${images.size} aspect=${aspectRatio ?: "none"} safety=${profile.name}"
            }
            val request = try {
                buildRequest(cfg, cfg.generateContentUrl(), s) {
                    post(buildRequestBody(prompt, images, aspectRatio, profile, cfg.apiMode).toRequestBody(JSON_MEDIA))
                }
            } catch (e: GeminiException) {
                DiagLog.log(DiagLog.AI) { "generate build_err model=$model err=${safeDiagError(e.message)}" }
                throw e
            }
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                DiagLog.log(DiagLog.AI) { "generate net_err model=$model dur=${DiagLog.ms(System.nanoTime() - started)}ms err=${safeDiagError(e.message)}" }
                throw GeminiException(s.geminiNetworkFailed(e.message), cause = e)
            }
            val parsed = response.use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = errorMessage(resp.code, text, s)
                    if (resp.code == 400 && i < profiles.lastIndex) {
                        DiagLog.log(DiagLog.AI) {
                            "generate retry_safety mode=${cfg.apiMode.name} model=$model from=${profile.name} to=${profiles[i + 1].name} code=400 dur=${DiagLog.ms(System.nanoTime() - started)}ms err=${safeDiagError(errMsg)}"
                        }
                        return@use null
                    }
                    DiagLog.log(DiagLog.AI) {
                        "generate http_err mode=${cfg.apiMode.name} model=$model code=${resp.code} safety=${profile.name} dur=${DiagLog.ms(System.nanoTime() - started)}ms err=${safeDiagError(errMsg)}"
                    }
                    throw GeminiException(errMsg, resp.code)
                }
                try {
                    parseResponse(text, s).also { res ->
                        acceptedSafety[cacheKey] = profile
                        DiagLog.log(DiagLog.AI) {
                            "generate ok mode=${cfg.apiMode.name} model=$model images=${res.images.size} textLen=${res.text.length} finish=${finishToken(res.finishReason)} safety=${profile.name} dur=${DiagLog.ms(System.nanoTime() - started)}ms"
                        }
                        if (res.images.isEmpty() && res.finishMessage.isNotBlank()) {
                            DiagLog.log(DiagLog.AI) { "generate no_image model=$model msg=${safeDiagError(res.finishMessage)}" }
                        }
                    }
                } catch (e: GeminiException) {
                    DiagLog.log(DiagLog.AI) { "generate parse_err model=$model dur=${DiagLog.ms(System.nanoTime() - started)}ms err=${safeDiagError(e.message)}" }
                    throw e
                }
            }
            if (parsed != null) return parsed
        }
        throw GeminiException(s.geminiParseFailed)
    }

    /**
     * One picture from the model. A reply without a picture that is not a policy block is retried
     * once (those are usually transient); a second one throws with the model's reason.
     */
    fun generateImage(prompt: String, images: List<InlineImage> = emptyList(), aspectRatio: String? = "3:4"): InlineImage {
        val first = generate(prompt, images, aspectRatio)
        if (first.images.isNotEmpty() || first.blockedByPolicy) return first.firstImage
        DiagLog.log(DiagLog.AI) { "generate retry reason=no_image finish=${finishToken(first.finishReason)}" }
        return generate(prompt, images, aspectRatio).firstImage
    }

    fun parseResponse(text: String, s: AppStrings = AppI18n.strings()): GeminiResult {
        val root = try {
            json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            throw GeminiException(s.geminiParseFailed, cause = e)
        }
        (root["promptFeedback"] as? JsonObject)?.get("blockReason")?.jsonPrimitive?.contentOrNull?.let {
            throw GeminiException(s.geminiSafetyBlocked(it))
        }
        val candidates = root["candidates"] as? JsonArray ?: throw GeminiException(s.geminiMissingCandidates)
        val images = ArrayList<InlineImage>()
        val sb = StringBuilder()
        var finishReason = ""
        var finishMessage = ""
        for (cand in candidates) {
            val c = cand.jsonObject
            if (finishReason.isEmpty()) finishReason = (c["finishReason"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (finishMessage.isEmpty()) finishMessage = (c["finishMessage"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val parts = (c["content"] as? JsonObject)?.get("parts") as? JsonArray ?: continue
            for (part in parts) {
                val p = part.jsonObject
                val inline = (p["inlineData"] ?: p["inline_data"]) as? JsonObject
                if (inline != null) {
                    val data = inline["data"]?.jsonPrimitive?.contentOrNull ?: continue
                    val mime = (inline["mimeType"] ?: inline["mime_type"])?.jsonPrimitive?.contentOrNull ?: "image/png"
                    val bytes = try {
                        // Strip line wrapping emitted by some proxies, then decode strictly so corrupt data is rejected.
                        Base64.getDecoder().decode(data.filterNot { it.isWhitespace() })
                    } catch (e: IllegalArgumentException) {
                        throw GeminiException(s.geminiCorruptImage, cause = e)
                    }
                    if (bytes.isEmpty()) throw GeminiException(s.geminiEmptyImage)
                    images += InlineImage(mime, bytes)
                }
                if ((p["thought"] as? JsonPrimitive)?.contentOrNull != "true") {
                    p["text"]?.jsonPrimitive?.contentOrNull?.let { sb.append(it) }
                }
            }
        }
        return GeminiResult(images, sb.toString(), finishReason, finishMessage)
    }

    /**
     * Connectivity check:
     * - Gemini API (`v1beta`): `GET {base}/v1beta/models/{model}`.
     * - Vertex AI (`v1`): `POST {base}/v1/publishers/google/models/{model}:countTokens`.
     * Returns a human-readable status line.
     */
    fun testConnectivity(s: AppStrings = AppI18n.strings()): String {
        val cfg = configProvider()
        val model = cfg.normalizedModel
        val host = sanitizedHost(cfg.normalizedBaseUrl)
        if (cfg.apiKey.isBlank()) {
            DiagLog.log(DiagLog.AI) { "ping err mode=${cfg.apiMode.name} model=$model reason=missing_api_key" }
            throw GeminiException(s.geminiMissingApiKeyShort)
        }
        val started = System.nanoTime()
        DiagLog.log(DiagLog.AI) { "ping start mode=${cfg.apiMode.name} model=$model host=$host" }
        val request = try {
            when (cfg.apiMode) {
                GeminiApiMode.GEMINI_API -> buildRequest(cfg, cfg.modelResourceUrl(model), s) { get() }
                GeminiApiMode.VERTEX_AI -> buildRequest(cfg, cfg.countTokensUrl(model), s) {
                    post("""{"contents":[{"role":"user","parts":[{"text":"ping"}]}]}""".toRequestBody(JSON_MEDIA))
                }
            }
        } catch (e: GeminiException) {
            DiagLog.log(DiagLog.AI) { "ping build_err mode=${cfg.apiMode.name} model=$model err=${safeDiagError(e.message)}" }
            throw e
        }
        val response = try {
            http.newCall(request).execute()
        } catch (e: IOException) {
            DiagLog.log(DiagLog.AI) { "ping net_err mode=${cfg.apiMode.name} model=$model dur=${DiagLog.ms(System.nanoTime() - started)}ms err=${safeDiagError(e.message)}" }
            throw GeminiException(s.geminiNetworkFailed(e.message), cause = e)
        }
        response.use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = errorMessage(resp.code, text, s)
                DiagLog.log(DiagLog.AI) {
                    "ping http_err mode=${cfg.apiMode.name} model=$model code=${resp.code} dur=${DiagLog.ms(System.nanoTime() - started)}ms err=${safeDiagError(errMsg)}"
                }
                throw GeminiException(errMsg, resp.code)
            }
            val name = runCatching {
                json.parseToJsonElement(text).jsonObject["displayName"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            DiagLog.log(DiagLog.AI) { "ping ok mode=${cfg.apiMode.name} model=$model dur=${DiagLog.ms(System.nanoTime() - started)}ms" }
            return s.geminiConnectSuccess(name ?: model)
        }
    }

    /** Builds a request, mapping malformed URLs / header values to [GeminiException] instead of crashing. */
    private fun buildRequest(
        cfg: GeminiConfig,
        url: String,
        s: AppStrings,
        method: Request.Builder.() -> Request.Builder,
    ): Request {
        val key = cfg.apiKey.filterNot { it.isWhitespace() }
        val httpUrl = url.toHttpUrlOrNull()
            ?: throw GeminiException(s.geminiInvalidBaseUrl(cfg.normalizedBaseUrl))
        return try {
            Request.Builder().url(httpUrl).header("x-goog-api-key", key).method().build()
        } catch (e: IllegalArgumentException) {
            throw GeminiException(s.geminiInvalidApiKeyChars, cause = e)
        }
    }

    private fun errorMessage(code: Int, body: String, s: AppStrings): String {
        val detail = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        val hint = when (code) {
            400 -> s.geminiHttp400
            401, 403 -> s.geminiHttp401_403
            404 -> s.geminiHttp404
            429 -> s.geminiHttp429
            in 500..599 -> s.geminiHttp5xx
            else -> s.geminiHttpOther
        }
        val sep = if (s.language == dev.xiaonuoboard.app.i18n.ResolvedLanguage.EN) ": " else "："
        return "$hint (HTTP $code)" + (detail?.let { "$sep$it" } ?: "")
    }

    private fun sanitizedHost(baseUrl: String): String =
        baseUrl.toHttpUrlOrNull()?.host ?: "invalid-url"

    private fun safeDiagError(raw: String?): String =
        DiagnosticLogRedactor.sanitizeAndRedactMessage(raw.orEmpty(), maxChars = 200)

    private fun finishToken(raw: String): String =
        raw.filter { it.isLetterOrDigit() || it == '_' }.take(40).ifEmpty { "none" }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        val SAFETY_CATEGORIES = listOf(
            "HARM_CATEGORY_HATE_SPEECH",
            "HARM_CATEGORY_DANGEROUS_CONTENT",
            "HARM_CATEGORY_SEXUALLY_EXPLICIT",
            "HARM_CATEGORY_HARASSMENT",
            "HARM_CATEGORY_CIVIC_INTEGRITY",
        )

        val SAFETY_CATEGORIES_VERTEX = SAFETY_CATEGORIES + listOf(
            "HARM_CATEGORY_IMAGE_HATE",
            "HARM_CATEGORY_IMAGE_DANGEROUS_CONTENT",
            "HARM_CATEGORY_IMAGE_HARASSMENT",
            "HARM_CATEGORY_IMAGE_SEXUALLY_EXPLICIT",
            "HARM_CATEGORY_JAILBREAK",
        )

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
