package dev.xiaonuoboard.app.data

import android.content.Context
import android.content.SharedPreferences
import dev.xiaonuoboard.app.ai.GeminiApiMode
import dev.xiaonuoboard.app.ai.GeminiConfig
import dev.xiaonuoboard.app.ai.GeminiModels
import dev.xiaonuoboard.app.ai.UnderstandingModels
import dev.xiaonuoboard.app.eink.BooxSdkMode
import dev.xiaonuoboard.app.eink.EinkMode
import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppLanguage
import dev.xiaonuoboard.app.writing.WritingIllustrationFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val language: AppLanguage = AppLanguage.SYSTEM,
    val apiKey: String = "",
    val baseUrl: String = GeminiModels.DEFAULT_BASE_URL,
    val model: String = GeminiModels.DEFAULT,
    val apiMode: GeminiApiMode = GeminiApiMode.GEMINI_API,
    val understandingModel: String = UnderstandingModels.DEFAULT,
    val einkMode: EinkMode = EinkMode.REGAL,
    val booxSdkMode: BooxSdkMode = BooxSdkMode.OFF,
    val soundEnabled: Boolean = false,
    val stylusOnly: Boolean = false,
    val stayInsideLines: Boolean = true,
    val ghostUnderlay: Boolean = false,
    val updateLastCheckMs: Long = 0L,
    val agentFeedbackEmail: String = "",
    val writingIllustrationFormat: WritingIllustrationFormat = WritingIllustrationFormat.VECTOR,
) {
    fun geminiConfig() = GeminiConfig(apiKey, baseUrl, model, apiMode)
}

/**
 * Parent settings persisted in private SharedPreferences (backup disabled in the manifest).
 * The API key is encrypted at rest with an Android Keystore AES-GCM key ([SecretCipher]).
 */
class SettingsStore internal constructor(
    private val prefs: SharedPreferences,
    private val encryptSecret: (String) -> String,
    private val decryptSecret: (String) -> String,
) {
    constructor(prefs: SharedPreferences) : this(prefs, SecretCipher::encrypt, SecretCipher::decrypt)
    constructor(context: Context) : this(context.getSharedPreferences("xiaonuo_settings", Context.MODE_PRIVATE))

    private val lock = Any()
    private val state = MutableStateFlow(load().also { AppI18n.setLanguage(it.language) })
    val settings: StateFlow<AppSettings> = state.asStateFlow()

    val current: AppSettings get() = state.value

    private fun load() = AppSettings(
        language = AppLanguage.fromStorageKey(prefs.getString(K_LANGUAGE, AppLanguage.SYSTEM.storageKey)),
        apiKey = decryptSecret(prefs.getString(K_KEY, "") ?: ""),
        baseUrl = prefs.getString(K_BASE, GeminiModels.DEFAULT_BASE_URL) ?: GeminiModels.DEFAULT_BASE_URL,
        model = prefs.getString(K_MODEL, GeminiModels.DEFAULT) ?: GeminiModels.DEFAULT,
        apiMode = runCatching { GeminiApiMode.valueOf(prefs.getString(K_API_MODE, GeminiApiMode.GEMINI_API.name)!!) }.getOrDefault(GeminiApiMode.GEMINI_API),
        understandingModel = prefs.getString(K_UNDERSTANDING_MODEL, UnderstandingModels.DEFAULT) ?: UnderstandingModels.DEFAULT,
        einkMode = runCatching { EinkMode.valueOf(prefs.getString(K_EINK, EinkMode.REGAL.name)!!) }.getOrDefault(EinkMode.REGAL),
        booxSdkMode = runCatching { BooxSdkMode.valueOf(prefs.getString(K_BOOX_SDK_MODE, BooxSdkMode.OFF.name)!!) }.getOrDefault(BooxSdkMode.OFF),
        soundEnabled = prefs.getBoolean(K_SOUND, false),
        stylusOnly = prefs.getBoolean(K_STYLUS, false),
        stayInsideLines = prefs.getBoolean(K_INSIDE, true),
        ghostUnderlay = prefs.getBoolean(K_GHOST, false),
        updateLastCheckMs = prefs.getLong(K_UPDATE_CHECK, 0L),
        agentFeedbackEmail = (prefs.getString(K_FEEDBACK_EMAIL, "") ?: "").trim(),
        writingIllustrationFormat = WritingIllustrationFormat.fromStorage(prefs.getString(K_WRITING_ILLUS_FMT, null)),
    )

    fun update(transform: (AppSettings) -> AppSettings) = synchronized(lock) {
        val prev = state.value
        val raw = transform(prev)
        val next = raw.copy(agentFeedbackEmail = raw.agentFeedbackEmail.trim())
        if (next == prev) return

        val editor = prefs.edit()
        if (next.language != prev.language) editor.putString(K_LANGUAGE, next.language.storageKey)
        if (next.apiKey != prev.apiKey) editor.putString(K_KEY, encryptSecret(next.apiKey))
        if (next.baseUrl != prev.baseUrl) editor.putString(K_BASE, next.baseUrl)
        if (next.model != prev.model) editor.putString(K_MODEL, next.model)
        if (next.apiMode != prev.apiMode) editor.putString(K_API_MODE, next.apiMode.name)
        if (next.understandingModel != prev.understandingModel) editor.putString(K_UNDERSTANDING_MODEL, next.understandingModel)
        if (next.einkMode != prev.einkMode) editor.putString(K_EINK, next.einkMode.name)
        if (next.booxSdkMode != prev.booxSdkMode) editor.putString(K_BOOX_SDK_MODE, next.booxSdkMode.name)
        if (next.soundEnabled != prev.soundEnabled) editor.putBoolean(K_SOUND, next.soundEnabled)
        if (next.stylusOnly != prev.stylusOnly) editor.putBoolean(K_STYLUS, next.stylusOnly)
        if (next.stayInsideLines != prev.stayInsideLines) editor.putBoolean(K_INSIDE, next.stayInsideLines)
        if (next.ghostUnderlay != prev.ghostUnderlay) editor.putBoolean(K_GHOST, next.ghostUnderlay)
        if (next.updateLastCheckMs != prev.updateLastCheckMs) editor.putLong(K_UPDATE_CHECK, next.updateLastCheckMs)
        if (next.agentFeedbackEmail != prev.agentFeedbackEmail) editor.putString(K_FEEDBACK_EMAIL, next.agentFeedbackEmail)
        if (next.writingIllustrationFormat != prev.writingIllustrationFormat) {
            editor.putString(K_WRITING_ILLUS_FMT, next.writingIllustrationFormat.storageKey)
        }
        editor.apply()

        if (next.language != prev.language) AppI18n.setLanguage(next.language)
        state.value = next
    }

    internal companion object {
        const val K_LANGUAGE = "ui_language"
        const val K_KEY = "gemini_api_key"
        const val K_BASE = "gemini_base_url"
        const val K_MODEL = "gemini_model"
        const val K_API_MODE = "gemini_api_mode"
        const val K_UNDERSTANDING_MODEL = "gemini_understanding_model"
        const val K_EINK = "eink_mode"
        const val K_BOOX_SDK_MODE = "boox_sdk_mode"
        const val K_SOUND = "sound_enabled"
        const val K_STYLUS = "stylus_only"
        const val K_INSIDE = "stay_inside"
        const val K_GHOST = "ghost_underlay"
        const val K_UPDATE_CHECK = "update_last_check_ms"
        const val K_FEEDBACK_EMAIL = "agent_feedback_email"
        const val K_WRITING_ILLUS_FMT = "writing_illustration_format"
    }
}

/**
 * Persists parent-edited Gemini [rawApiKey] / [rawBaseUrl] drafts only when their normalized values
 * differ from [store]'s current state. Returns `true` when an update was committed.
 */
internal fun persistGeminiDraftIfDirty(
    store: SettingsStore,
    rawApiKey: String,
    rawBaseUrl: String,
): Boolean {
    val trimmedKey = rawApiKey.trim()
    val cur = store.current
    val defaultBase = if (cur.apiMode == GeminiApiMode.VERTEX_AI) GeminiModels.DEFAULT_VERTEX_BASE_URL else GeminiModels.DEFAULT_BASE_URL
    val normalizedBaseUrl = rawBaseUrl.trim().ifBlank { defaultBase }
    if (trimmedKey == cur.apiKey && normalizedBaseUrl == cur.baseUrl) return false
    var changed = false
    store.update { prev ->
        if (trimmedKey == prev.apiKey && normalizedBaseUrl == prev.baseUrl) {
            prev
        } else {
            changed = true
            prev.copy(apiKey = trimmedKey, baseUrl = normalizedBaseUrl)
        }
    }
    return changed
}
