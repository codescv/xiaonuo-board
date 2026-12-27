package dev.xiaonuoboard.app

import android.content.SharedPreferences
import dev.xiaonuoboard.app.ai.PromptBuilder
import dev.xiaonuoboard.app.data.AppSettings
import dev.xiaonuoboard.app.data.DiagLogExporter
import dev.xiaonuoboard.app.data.SettingsStore
import dev.xiaonuoboard.app.eink.BooxSdkMode
import dev.xiaonuoboard.app.eink.EinkMode
import dev.xiaonuoboard.app.eink.OnyxEinkBridge
import dev.xiaonuoboard.app.engine.BrushSize
import dev.xiaonuoboard.app.engine.KaleidoPalette
import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppLanguage
import dev.xiaonuoboard.app.i18n.AppStrings
import dev.xiaonuoboard.app.i18n.EnStrings
import dev.xiaonuoboard.app.i18n.JaStrings
import dev.xiaonuoboard.app.i18n.ResolvedLanguage
import dev.xiaonuoboard.app.i18n.ZhStrings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class I18nTest {

    private val cjkRegex = Regex("[\u4E00-\u9FFF]")
    private val kanaRegex = Regex("[\u3040-\u30FF]")

    /** Technical proper nouns / identifiers permitted alongside CJK/Kana in localized UI strings. */
    private val allowedAsciiTokens = setOf(
        "AI", "Agent", "BOOX", "Onyx", "REGAL", "EPD", "TouchHelper", "Gemini", "Vertex", "GitHub", "OTA",
        "PNG", "APK", "SDK", "API", "Key", "Base", "URL", "SHA-256", "SHA", "HTTP", "v1beta", "v1",
        "Android", "Releases", "1-bit", "bit", "arm64", "https", "candidates",
        "gemini-xxx-image", "gemini", "xxx", "image", "v", "A", "Z", "Aa", "Bb", "Cc", "Dd", "Ee",
        "Ff", "Gg", "Hh", "Ii", "Jj", "Kk", "Ll", "Mm", "Nn", "Oo", "Pp", "Qq", "Rr", "Ss", "Tt",
        "Uu", "Vv", "Ww", "Xx", "Yy", "Zz", "UFO", "MB", "KB", "s", "d", "MM", "dd", "HH", "mm",
    )

    private val resRoot: File = listOf("src/main/res", "app/src/main/res")
        .map { File(it) }
        .firstOrNull { File(it, "values/strings.xml").exists() }
        ?: error("res directory not found")

    @After
    fun tearDown() {
        AppI18n.resetForTest()
    }

    @Test
    fun systemLanguageResolutionMapsZhJaAndOtherToEn() {
        assertEquals(ResolvedLanguage.ZH, AppLanguage.SYSTEM.resolve(Locale.SIMPLIFIED_CHINESE))
        assertEquals(ResolvedLanguage.ZH, AppLanguage.SYSTEM.resolve(Locale.TRADITIONAL_CHINESE))
        assertEquals(ResolvedLanguage.ZH, AppLanguage.SYSTEM.resolve(Locale.forLanguageTag("zh-SG")))
        assertEquals(ResolvedLanguage.JA, AppLanguage.SYSTEM.resolve(Locale.JAPANESE))
        assertEquals(ResolvedLanguage.JA, AppLanguage.SYSTEM.resolve(Locale.JAPAN))
        assertEquals(ResolvedLanguage.EN, AppLanguage.SYSTEM.resolve(Locale.US))
        assertEquals(ResolvedLanguage.EN, AppLanguage.SYSTEM.resolve(Locale.UK))
        assertEquals(ResolvedLanguage.EN, AppLanguage.SYSTEM.resolve(Locale.FRANCE))
        assertEquals(ResolvedLanguage.EN, AppLanguage.SYSTEM.resolve(Locale.GERMANY))
        assertEquals(ResolvedLanguage.EN, AppLanguage.SYSTEM.resolve(Locale.KOREA))

        // Explicit selections ignore system locale.
        assertEquals(ResolvedLanguage.ZH, AppLanguage.ZH.resolve(Locale.US))
        assertEquals(ResolvedLanguage.EN, AppLanguage.EN.resolve(Locale.SIMPLIFIED_CHINESE))
        assertEquals(ResolvedLanguage.JA, AppLanguage.JA.resolve(Locale.SIMPLIFIED_CHINESE))
    }

    @Test
    fun settingsStorePersistsLanguageRoundTripAndDefaultsToSystem() {
        val prefs = InMemorySharedPreferences()
        val store1 = SettingsStore(prefs)
        assertEquals(AppLanguage.SYSTEM, store1.current.language)

        for (lang in listOf(AppLanguage.EN, AppLanguage.JA, AppLanguage.ZH, AppLanguage.SYSTEM)) {
            store1.update { it.copy(language = lang) }
            assertEquals(lang, store1.current.language)
            val reloaded = SettingsStore(prefs)
            assertEquals("persisted $lang", lang, reloaded.current.language)
        }

        // Invalid / unknown stored value degrades gracefully to SYSTEM.
        prefs.edit().putString("ui_language", "xx-invalid").apply()
        assertEquals(AppLanguage.SYSTEM, SettingsStore(prefs).current.language)

        // Agent feedback email defaults to empty string and persists trimmed across reloads.
        assertEquals("", store1.current.agentFeedbackEmail)
        store1.update { it.copy(agentFeedbackEmail = "  agent@example.com  ") }
        assertEquals("agent@example.com", SettingsStore(prefs).current.agentFeedbackEmail)
    }

    @Test
    fun allLanguagesHaveFullKeyParityAndNonEmptyStrings() {
        val zh = ZhStrings.allEntries()
        val en = EnStrings.allEntries()
        val ja = JaStrings.allEntries()

        assertTrue("expected substantial string table", zh.size >= 150)
        assertEquals("ZH vs EN key parity", zh.keys, en.keys)
        assertEquals("ZH vs JA key parity", zh.keys, ja.keys)

        for (pack in AppStrings.ALL) {
            val entries = pack.allEntries()
            for ((k, v) in entries) {
                assertTrue("${pack.language.code}.$k must not be blank", v.isNotBlank())
            }
            assertEquals(
                "${pack.language.code} crayons keys",
                KaleidoPalette.CRAYONS.map { it.id }.toSet(),
                pack.crayons.keys,
            )

            // Verify all enum helpers & format templates render without error.
            BrushSize.entries.forEach { assertTrue(it.label(pack).isNotBlank()) }
            EinkMode.entries.forEach { assertTrue(it.label(pack).isNotBlank()) }
            BooxSdkMode.entries.forEach { assertTrue(it.label(pack).isNotBlank()) }
            PromptBuilder.Difficulty.entries.forEach { assertTrue(it.label(pack).isNotBlank()) }
            assertTrue(pack.pagerInfo(1, 3, 10).isNotBlank())
            assertTrue(pack.parentGatePrompt("3 × 4 = ?").isNotBlank())
            assertTrue(pack.homeWorksTitle(5).contains("5"))
            assertTrue(pack.dataTabPictures(3).contains("3"))
            assertTrue(pack.dataPictureImported("test").contains("test"))
            assertTrue(pack.writingPackCards("Alphabet", 26).contains("26"))
            assertTrue(pack.writingImportPackOk("Numbers").contains("Numbers"))
            assertTrue(pack.writingImportPackFailed("err").contains("err"))
            assertTrue(pack.writingScoreBadge(95).contains("95"))
            assertTrue(pack.writingRowUpper("A").contains("A"))
            assertTrue(pack.writingRowLower("a").contains("a"))
            assertTrue(pack.writingRowCombo("Aa").contains("Aa"))
            assertTrue(pack.writingRowPracticeMore("1").contains("1"))
            assertTrue(pack.writingRowFreeSection("1").contains("1"))
            assertTrue(pack.writingTryYourself("Aa").contains("Aa"))
            assertTrue(pack.writingGradePoints(92).contains("92"))
            assertTrue(pack.writingGradeNeatness(88).contains("88"))
            assertTrue(pack.writingGradeCoverage(90).contains("90"))
            assertTrue(pack.writingGradeAttempted(5, 15).contains("5"))
            assertTrue(pack.galleryInProgress(55).isNotBlank())
            assertTrue(pack.settingsDiagDesc(500, 12).isNotBlank())
            assertTrue(pack.otaDownloadingPct("v1.1.9", 42, "5.2", "/ 12.3 MB", " · 512 KB/s").isNotBlank())
            assertTrue(pack.otaDownloadingNoPct("v1.1.9", "5.2", "MB", "").isNotBlank())
            assertTrue(pack.updateApkDowngrade(10L, 11L).isNotBlank())
            assertTrue(pack.feedbackSubtitleConfigured("agent@example.com").contains("agent@example.com"))
            assertTrue(pack.feedbackSubjectPreview("xiaonuo-board: [v1.1.18] test").contains("xiaonuo-board: [v1.1.18] test"))
            assertTrue(pack.charsTitle(3).contains("3"))
            assertTrue(pack.charsImported(2).contains("2"))
            assertTrue(pack.charsImportFailed("oops").contains("oops"))
            assertTrue(pack.genCharactersLabel(4).contains("4"))
            assertTrue(pack.genTooManyCharacters(4).contains("4"))
            assertTrue(pack.genHeard("hello").contains("hello"))
            assertTrue(pack.genHeardCharacters("Elsa").contains("Elsa"))
            assertTrue(OnyxEinkBridge.statusText(pack).contains("BOOX"))
        }
    }

    @Test
    fun zeroBilingualLeaksAcrossStringsAndDiagHeader() {
        // English pack must contain ZERO CJK or Japanese Kana characters.
        for ((k, v) in EnStrings.allEntries()) {
            assertFalse("EN.$k leaked CJK: $v", cjkRegex.containsMatchIn(v))
            assertFalse("EN.$k leaked Kana: $v", kanaRegex.containsMatchIn(v))
        }

        // Chinese pack must contain ZERO Japanese Kana and no non-technical English words.
        for ((k, v) in ZhStrings.allEntries()) {
            assertFalse("ZH.$k leaked Kana: $v", kanaRegex.containsMatchIn(v))
            if (k != "galleryDatePattern") assertNoUnexpectedEnglishWords("ZH.$k", v)
        }

        // Japanese pack must contain no non-technical English words.
        for ((k, v) in JaStrings.allEntries()) {
            if (k != "galleryDatePattern") assertNoUnexpectedEnglishWords("JA.$k", v)
        }

        // Date patterns must be valid SimpleDateFormat patterns for their respective locales.
        for (pack in AppStrings.ALL) {
            val formatted = java.text.SimpleDateFormat(pack.galleryDatePattern, pack.language.toLocale()).format(java.util.Date(0L))
            assertTrue("${pack.language.code} galleryDatePattern formatted", formatted.isNotBlank())
        }

        // Diagnostic report header must not be bilingual CN+EN.
        val report = DiagLogExporter.buildReport(AppSettings(language = AppLanguage.EN), nowMillis = 0L)
        val firstLine = report.lineSequence().first()
        assertEquals("=== XiaonuoBoard diagnostic log ===", firstLine)
        assertFalse("diag header leaked CJK: $firstLine", cjkRegex.containsMatchIn(firstLine))
    }

    @Test
    fun promptBuilderModelPromptsRemainEnglishAcrossAllUiLanguages() {
        for (lang in ResolvedLanguage.entries) {
            AppI18n.setResolved(lang)
            val prompts = listOf(
                PromptBuilder.COLORIZE,
                PromptBuilder.colorize(2),
                PromptBuilder.scene("A cat on a hill.", referenceCount = 0, PromptBuilder.Difficulty.EASY),
                PromptBuilder.scene("Two friends.", referenceCount = 2, PromptBuilder.Difficulty.STANDARD),
            )
            for (p in prompts) {
                assertFalse("prompt must remain English in $lang: $p", cjkRegex.containsMatchIn(p))
                assertFalse("prompt must remain English in $lang: $p", kanaRegex.containsMatchIn(p))
            }
            assertTrue(prompts[2].contains("black-and-white toddler coloring book page"))
        }
    }

    @Test
    fun androidStringResourcesDefineLocalizedAppNames() {
        val enXml = File(resRoot, "values/strings.xml").readText()
        val zhXml = File(resRoot, "values-zh-rCN/strings.xml").readText()
        val jaXml = File(resRoot, "values-ja/strings.xml").readText()

        assertTrue(enXml.contains("<string name=\"app_name\">XiaonuoBoard</string>"))
        assertTrue(zhXml.contains("<string name=\"app_name\">小诺画板</string>"))
        assertTrue(jaXml.contains("<string name=\"app_name\">シャオヌオお絵かき</string>"))
    }

    private fun assertNoUnexpectedEnglishWords(key: String, value: String) {
        // Strip printf placeholders like %1$s, %s, %d before scanning ASCII words.
        val stripped = value.replace(Regex("%(\\d+\\$)?[sd]"), " ")
        val words = Regex("[A-Za-z][A-Za-z0-9-]*").findAll(stripped).map { it.value }.toList()
        val unexpected = words.filterNot { it in allowedAsciiTokens }
        assertTrue("$key has unexpected non-technical English words $unexpected in '$value'", unexpected.isEmpty())
    }

    /** Minimal pure-JVM in-memory SharedPreferences for testing [SettingsStore] persistence. */
    private class InMemorySharedPreferences : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            map[key] as? MutableSet<String> ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                if (clearAll) map.clear()
                pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
                return true
            }
            override fun apply() { commit() }
        }
    }
}
