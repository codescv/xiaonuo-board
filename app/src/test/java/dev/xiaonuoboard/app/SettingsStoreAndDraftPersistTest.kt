package dev.xiaonuoboard.app

import android.content.SharedPreferences
import dev.xiaonuoboard.app.ai.GeminiApiMode
import dev.xiaonuoboard.app.ai.GeminiModels
import dev.xiaonuoboard.app.ai.UnderstandingModels
import dev.xiaonuoboard.app.data.SettingsStore
import dev.xiaonuoboard.app.data.persistGeminiDraftIfDirty
import dev.xiaonuoboard.app.eink.BooxSdkMode
import dev.xiaonuoboard.app.eink.EinkMode
import dev.xiaonuoboard.app.i18n.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SettingsStoreAndDraftPersistTest {

    private val syntheticKey1 = "test-key-synthetic-1234"
    private val syntheticKey2 = "test-key-synthetic-5678"
    private val syntheticUrl = "https://api.example.com/v1"
    private val syntheticProxyUrl = "https://proxy.example.com/v1"

    private class FakeCipher {
        val encryptCalls = AtomicInteger(0)
        val decryptCalls = AtomicInteger(0)

        fun encrypt(plain: String): String {
            val n = encryptCalls.incrementAndGet()
            return if (plain.isEmpty()) "" else "enc:v1:nonce$n:$plain"
        }

        fun decrypt(stored: String): String {
            decryptCalls.incrementAndGet()
            return if (stored.startsWith("enc:v1:")) stored.substringAfterLast(':') else stored
        }
    }

    @Test
    fun unchangedUpdatePerformsZeroWritesAndZeroEncryptCalls() {
        val prefs = CountingSharedPreferences()
        val cipher = FakeCipher()
        val store = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)

        // Seed an encrypted key once.
        store.update { it.copy(apiKey = syntheticKey1, agentFeedbackEmail = "  feedback@example.com  ") }
        assertEquals(1, cipher.encryptCalls.get())
        assertEquals(1, prefs.applyCount.get())
        assertEquals("feedback@example.com", store.current.agentFeedbackEmail)

        // Reset counters and run no-op updates (including untrimmed-whitespace-equivalent email).
        cipher.encryptCalls.set(0)
        prefs.resetCounters()

        store.update { it }
        store.update { it.copy(stayInsideLines = it.stayInsideLines, apiKey = syntheticKey1) }
        store.update { it.copy(agentFeedbackEmail = "   feedback@example.com  ") }

        assertEquals("no-op update must not call edit()", 0, prefs.editCount.get())
        assertEquals("no-op update must not call apply()", 0, prefs.applyCount.get())
        assertEquals("no-op update must not invoke SecretCipher.encrypt()", 0, cipher.encryptCalls.get())
    }

    @Test
    fun togglingNonKeySettingsNeverReEncryptsOrTouchesStoredApiKey() {
        val prefs = CountingSharedPreferences()
        val cipher = FakeCipher()
        val store = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)

        store.update { it.copy(apiKey = syntheticKey1) }
        val originalCiphertext = prefs.getString(SettingsStore.K_KEY, "")
        assertTrue(originalCiphertext!!.startsWith("enc:v1:nonce1:"))
        assertEquals(1, cipher.encryptCalls.get())

        cipher.encryptCalls.set(0)
        prefs.resetCounters()

        // Canvas toggles + UpdateManager timestamp + settings toggles (all unrelated to apiKey).
        store.update { it.copy(stayInsideLines = false) }
        store.update { it.copy(stylusOnly = true) }
        store.update { it.copy(ghostUnderlay = true) }
        store.update { it.copy(updateLastCheckMs = 1_700_000_123_456L) }
        store.update { it.copy(einkMode = EinkMode.FAST) }
        store.update { it.copy(booxSdkMode = BooxSdkMode.FULL) }
        store.update { it.copy(soundEnabled = true) }
        store.update { it.copy(language = AppLanguage.EN) }
        store.update { it.copy(model = "synthetic-model-v1") }
        store.update { it.copy(baseUrl = syntheticUrl) }

        assertEquals("non-key updates must perform 0 encrypt() calls", 0, cipher.encryptCalls.get())
        assertFalse("K_KEY must never be written on non-key updates", SettingsStore.K_KEY in prefs.writtenKeys)
        assertEquals("stored K_KEY ciphertext must be preserved byte-for-byte", originalCiphertext, prefs.getString(SettingsStore.K_KEY, ""))

        // Reloading from prefs still decrypts the original synthetic key + updated settings.
        val reloaded = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)
        assertEquals(syntheticKey1, reloaded.current.apiKey)
        assertFalse(reloaded.current.stayInsideLines)
        assertTrue(reloaded.current.stylusOnly)
        assertTrue(reloaded.current.ghostUnderlay)
        assertEquals(1_700_000_123_456L, reloaded.current.updateLastCheckMs)
        assertEquals(syntheticUrl, reloaded.current.baseUrl)
    }

    @Test
    fun changingApiKeyEncryptsAndPersistsNewValueAndSupportsClearing() {
        val prefs = CountingSharedPreferences()
        val cipher = FakeCipher()
        val store = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)

        store.update { it.copy(apiKey = syntheticKey1) }
        assertEquals(1, cipher.encryptCalls.get())
        val firstStored = prefs.getString(SettingsStore.K_KEY, "")!!
        assertTrue(firstStored.startsWith("enc:v1:nonce1:"))
        assertEquals(syntheticKey1, SettingsStore(prefs, cipher::encrypt, cipher::decrypt).current.apiKey)

        // Rotate key -> encrypts once and persists new ciphertext.
        store.update { it.copy(apiKey = syntheticKey2) }
        assertEquals(2, cipher.encryptCalls.get())
        val secondStored = prefs.getString(SettingsStore.K_KEY, "")!!
        assertTrue(secondStored.startsWith("enc:v1:nonce2:"))
        assertEquals(syntheticKey2, SettingsStore(prefs, cipher::encrypt, cipher::decrypt).current.apiKey)

        // Clear key -> persists empty string cleanly.
        store.update { it.copy(apiKey = "") }
        assertEquals(3, cipher.encryptCalls.get())
        assertEquals("", prefs.getString(SettingsStore.K_KEY, null))
        assertEquals("", SettingsStore(prefs, cipher::encrypt, cipher::decrypt).current.apiKey)
    }

    @Test
    fun persistGeminiDraftIfDirtySavesOnlyWhenNormalizedFieldsDiffer() {
        val prefs = CountingSharedPreferences()
        val cipher = FakeCipher()
        val store = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)

        // Initially empty key + default baseUrl: blank draft or default baseUrl must do 0 writes.
        assertFalse(persistGeminiDraftIfDirty(store, "   ", "   "))
        assertFalse(persistGeminiDraftIfDirty(store, "", GeminiModels.DEFAULT_BASE_URL))
        assertEquals(0, prefs.applyCount.get())
        assertEquals(0, cipher.encryptCalls.get())

        // User edits apiKey and baseUrl, then leaves via system Back / onImported / dispose.
        assertTrue(persistGeminiDraftIfDirty(store, "  $syntheticKey1  ", "  $syntheticUrl  "))
        assertEquals(syntheticKey1, store.current.apiKey)
        assertEquals(syntheticUrl, store.current.baseUrl)
        assertEquals(1, cipher.encryptCalls.get())
        assertEquals(1, prefs.applyCount.get())

        // Subsequent onDispose after Save / Back button must be a complete no-op (no duplicate writes).
        prefs.resetCounters()
        cipher.encryptCalls.set(0)
        assertFalse(persistGeminiDraftIfDirty(store, " $syntheticKey1 ", syntheticUrl))
        assertEquals(0, prefs.editCount.get())
        assertEquals(0, prefs.applyCount.get())
        assertEquals(0, cipher.encryptCalls.get())

        // Changing ONLY baseUrl must persist baseUrl with 0 encrypt() calls and preserve K_KEY.
        val storedKeyBefore = prefs.getString(SettingsStore.K_KEY, "")
        assertTrue(persistGeminiDraftIfDirty(store, syntheticKey1, syntheticProxyUrl))
        assertEquals(syntheticProxyUrl, store.current.baseUrl)
        assertEquals(0, cipher.encryptCalls.get())
        assertFalse(SettingsStore.K_KEY in prefs.writtenKeys)
        assertEquals(storedKeyBefore, prefs.getString(SettingsStore.K_KEY, ""))

        // Clearing baseUrl restores DEFAULT_BASE_URL without re-encrypting apiKey.
        prefs.resetCounters()
        assertTrue(persistGeminiDraftIfDirty(store, syntheticKey1, "   "))
        assertEquals(GeminiModels.DEFAULT_BASE_URL, store.current.baseUrl)
        assertEquals(0, cipher.encryptCalls.get())

        // Calling again with blank baseUrl now matches DEFAULT_BASE_URL -> no-op.
        prefs.resetCounters()
        assertFalse(persistGeminiDraftIfDirty(store, syntheticKey1, ""))
        assertEquals(0, prefs.applyCount.get())
    }

    @Test
    fun synchronizedUpdatePreventsLostUpdatesAcrossThreads() {
        val prefs = CountingSharedPreferences()
        val cipher = FakeCipher()
        val store = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)

        val iterations = 100
        val start = CountDownLatch(1)
        val done = CountDownLatch(2)
        val pool = Executors.newFixedThreadPool(2)
        try {
            pool.execute {
                start.await()
                repeat(iterations) {
                    store.update { s -> s.copy(updateLastCheckMs = s.updateLastCheckMs + 1L) }
                }
                done.countDown()
            }
            pool.execute {
                start.await()
                repeat(iterations) { i ->
                    store.update { s -> s.copy(stayInsideLines = (i % 2 == 0)) }
                }
                done.countDown()
            }
            start.countDown()
            assertTrue(done.await(10, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }

        assertEquals(iterations.toLong(), store.current.updateLastCheckMs)
        assertEquals(0, cipher.encryptCalls.get())
    }

    @Test
    fun understandingModelDefaultsToFlashLiteAndPersists() {
        val prefs = CountingSharedPreferences()
        val cipher = FakeCipher()
        val store = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)

        assertEquals(UnderstandingModels.DEFAULT, store.current.understandingModel)
        store.update { it.copy(understandingModel = "gemini-helium") }

        assertEquals("gemini-helium", store.current.understandingModel)
        assertTrue(SettingsStore.K_UNDERSTANDING_MODEL in prefs.writtenKeys)
        assertFalse(SettingsStore.K_KEY in prefs.writtenKeys)
        assertEquals(0, cipher.encryptCalls.get())

        val reloaded = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)
        assertEquals("gemini-helium", reloaded.current.understandingModel)
    }

    @Test
    fun apiModeDefaultsToGeminiApiAndPersists() {
        val prefs = CountingSharedPreferences()
        val cipher = FakeCipher()
        val store = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)

        assertEquals(GeminiApiMode.GEMINI_API, store.current.apiMode)
        store.update { it.copy(apiMode = GeminiApiMode.VERTEX_AI) }

        assertEquals(GeminiApiMode.VERTEX_AI, store.current.apiMode)
        assertTrue(SettingsStore.K_API_MODE in prefs.writtenKeys)
        assertFalse(SettingsStore.K_KEY in prefs.writtenKeys)
        assertEquals(0, cipher.encryptCalls.get())

        val reloaded = SettingsStore(prefs, cipher::encrypt, cipher::decrypt)
        assertEquals(GeminiApiMode.VERTEX_AI, reloaded.current.apiMode)
        assertEquals(GeminiApiMode.VERTEX_AI, reloaded.current.geminiConfig().apiMode)
    }

    /** Thread-safe pure-JVM SharedPreferences double that records edits, applies, and written keys. */
    private class CountingSharedPreferences : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()
        val editCount = AtomicInteger(0)
        val applyCount = AtomicInteger(0)
        val writtenKeys: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())

        fun resetCounters() {
            editCount.set(0)
            applyCount.set(0)
            writtenKeys.clear()
        }

        @Synchronized override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        @Synchronized override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        @Synchronized override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            map[key] as? MutableSet<String> ?: defValues
        @Synchronized override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        @Synchronized override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        @Synchronized override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        @Synchronized override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        @Synchronized override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor {
            editCount.incrementAndGet()
            return object : SharedPreferences.Editor {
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
                    synchronized(this@CountingSharedPreferences) {
                        if (clearAll) map.clear()
                        pending.forEach { (k, v) ->
                            writtenKeys += k
                            if (v == null) map.remove(k) else map[k] = v
                        }
                    }
                    return true
                }
                override fun apply() {
                    applyCount.incrementAndGet()
                    commit()
                }
            }
        }
    }
}
