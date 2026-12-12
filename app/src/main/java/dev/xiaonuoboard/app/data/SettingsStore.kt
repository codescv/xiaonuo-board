package dev.xiaonuoboard.app.data

import android.content.Context
import android.content.SharedPreferences
import dev.xiaonuoboard.app.ai.GeminiConfig
import dev.xiaonuoboard.app.ai.GeminiModels
import dev.xiaonuoboard.app.eink.BooxSdkMode
import dev.xiaonuoboard.app.eink.EinkMode
import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val language: AppLanguage = AppLanguage.SYSTEM,
    val apiKey: String = "",
    val baseUrl: String = GeminiModels.DEFAULT_BASE_URL,
    val model: String = GeminiModels.DEFAULT,
    val einkMode: EinkMode = EinkMode.REGAL,
    val booxSdkMode: BooxSdkMode = BooxSdkMode.OFF,
    val soundEnabled: Boolean = false,
    val stylusOnly: Boolean = false,
    val stayInsideLines: Boolean = true,
    val ghostUnderlay: Boolean = false,
    val updateLastCheckMs: Long = 0L,
    val agentFeedbackEmail: String = "",
) {
    fun geminiConfig() = GeminiConfig(apiKey, baseUrl, model)
}

/**
 * Parent settings persisted in private SharedPreferences (backup disabled in the manifest).
 * The API key is encrypted at rest with an Android Keystore AES-GCM key ([SecretCipher]).
 */
class SettingsStore(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("xiaonuo_settings", Context.MODE_PRIVATE))

    private val state = MutableStateFlow(load().also { AppI18n.setLanguage(it.language) })
    val settings: StateFlow<AppSettings> = state.asStateFlow()

    val current: AppSettings get() = state.value

    private fun load() = AppSettings(
        language = AppLanguage.fromStorageKey(prefs.getString(K_LANGUAGE, AppLanguage.SYSTEM.storageKey)),
        apiKey = SecretCipher.decrypt(prefs.getString(K_KEY, "") ?: ""),
        baseUrl = prefs.getString(K_BASE, GeminiModels.DEFAULT_BASE_URL) ?: GeminiModels.DEFAULT_BASE_URL,
        model = prefs.getString(K_MODEL, GeminiModels.DEFAULT) ?: GeminiModels.DEFAULT,
        einkMode = runCatching { EinkMode.valueOf(prefs.getString(K_EINK, EinkMode.REGAL.name)!!) }.getOrDefault(EinkMode.REGAL),
        booxSdkMode = runCatching { BooxSdkMode.valueOf(prefs.getString(K_BOOX_SDK_MODE, BooxSdkMode.OFF.name)!!) }.getOrDefault(BooxSdkMode.OFF),
        soundEnabled = prefs.getBoolean(K_SOUND, false),
        stylusOnly = prefs.getBoolean(K_STYLUS, false),
        stayInsideLines = prefs.getBoolean(K_INSIDE, true),
        ghostUnderlay = prefs.getBoolean(K_GHOST, false),
        updateLastCheckMs = prefs.getLong(K_UPDATE_CHECK, 0L),
        agentFeedbackEmail = (prefs.getString(K_FEEDBACK_EMAIL, "") ?: "").trim(),
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val s = transform(state.value)
        prefs.edit()
            .putString(K_LANGUAGE, s.language.storageKey)
            .putString(K_KEY, SecretCipher.encrypt(s.apiKey))
            .putString(K_BASE, s.baseUrl)
            .putString(K_MODEL, s.model)
            .putString(K_EINK, s.einkMode.name)
            .putString(K_BOOX_SDK_MODE, s.booxSdkMode.name)
            .putBoolean(K_SOUND, s.soundEnabled)
            .putBoolean(K_STYLUS, s.stylusOnly)
            .putBoolean(K_INSIDE, s.stayInsideLines)
            .putBoolean(K_GHOST, s.ghostUnderlay)
            .putLong(K_UPDATE_CHECK, s.updateLastCheckMs)
            .putString(K_FEEDBACK_EMAIL, s.agentFeedbackEmail.trim())
            .apply()
        AppI18n.setLanguage(s.language)
        state.value = s
    }

    private companion object {
        const val K_LANGUAGE = "ui_language"
        const val K_KEY = "gemini_api_key"
        const val K_BASE = "gemini_base_url"
        const val K_MODEL = "gemini_model"
        const val K_EINK = "eink_mode"
        const val K_BOOX_SDK_MODE = "boox_sdk_mode"
        const val K_SOUND = "sound_enabled"
        const val K_STYLUS = "stylus_only"
        const val K_INSIDE = "stay_inside"
        const val K_GHOST = "ghost_underlay"
        const val K_UPDATE_CHECK = "update_last_check_ms"
        const val K_FEEDBACK_EMAIL = "agent_feedback_email"
    }
}
