package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.ai.GeminiConfig
import dev.xiaonuoboard.app.ai.GeminiImageClient
import dev.xiaonuoboard.app.data.AndroidLogcatReader
import dev.xiaonuoboard.app.data.AppSettings
import dev.xiaonuoboard.app.data.CrashLogRecorder
import dev.xiaonuoboard.app.data.DiagLogExporter
import dev.xiaonuoboard.app.eink.DiagLog
import dev.xiaonuoboard.app.eink.DiagRingBuffer
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Base64
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class DiagFeedbackReportAndCrashTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("xiaonuo-diag-test").toFile()
    }

    @After
    fun tearDown() {
        DiagLog.clear()
        tempDir.deleteRecursively()
    }

    @Test
    fun ringBufferEnforcesEntryAnd256KiBByteCapAnd10MinCutoff() {
        var mono = 100L
        var wall = 1_700_000_000_000L
        val ring = DiagRingBuffer.create(
            capacity = DiagRingBuffer.DEFAULT_CAPACITY,
            maxBytes = DiagRingBuffer.DEFAULT_MAX_BYTES,
            clockMs = { mono },
            wallClockMs = { wall },
        )

        // Log 5,000 entries totaling >512 KiB.
        val payload = "x".repeat(160)
        for (i in 1..5_000) {
            ring.log("STROKE", "n=$i $payload")
            mono += 1L
            wall += 100L
        }
        assertTrue("count <= 2000: ${ring.count}", ring.count <= 2000)
        assertTrue("byteSize <= 256 KiB: ${ring.byteSize}", ring.byteSize <= 256 * 1024)
        assertEquals(5_000L, ring.totalLogged)
        assertEquals(5_000L - ring.count, ring.dropped)
        // Newest entry is retained.
        assertTrue(ring.snapshot().last().msg.startsWith("n=5000 "))

        // 10-minute wall-clock window filtering via 4th parallel array.
        val windowed = DiagRingBuffer.create(
            capacity = 20,
            clockMs = { mono },
            wallClockMs = { wall },
        )
        val now = 1_700_001_000_000L
        wall = now - 600_001L // 1 ms outside 10 min
        windowed.log("OLD", "too-old")
        wall = now - 600_000L // exact boundary
        windowed.log("EDGE", "at-cutoff")
        wall = now - 30_000L
        windowed.log("NEW", "recent")

        val recent = windowed.snapshotRecent(windowMs = 600_000L, nowWallMs = now)
        assertEquals(listOf("at-cutoff", "recent"), recent.map { it.msg })
    }

    @Test
    fun hotPathRingBufferDoesNotRedactWhileExportAndCrashDo() {
        val secret = "AIzaSyHotPathSecret01234567890123"
        val ring = DiagRingBuffer.create(capacity = 10, wallClockMs = { 1_700_000_000_000L })
        ring.log("AI", "token_leak=$secret")
        // Fold-in #B9: hot path stays regex-free.
        assertTrue(ring.snapshot().single().msg.contains(secret))

        // Export redacts it.
        val report = DiagLogExporter.buildRecentFeedbackReport(
            settings = AppSettings(apiKey = "AIzaSySettingsKey012345678901234"),
            subject = "xiaonuo-board: [v1.1.18] test",
            userTitle = "bug",
            userDetails = "details with password=mysecret",
            versionName = "1.1.18",
            versionCode = 21,
            deviceInfo = sampleDevice(),
            ringBuffer = ring,
            stateSnapshot = mapOf("proxy" to "https://user:pass123@example.com/api"),
            booxSummary = "not-boox",
            nowMillis = 1_700_000_001_000L,
            zone = ZoneOffset.UTC,
        )
        assertFalse("ring secret must be redacted on export", report.contains(secret))
        assertFalse("settings API key must never appear", report.contains("AIzaSySettingsKey012345678901234"))
        assertFalse("user detail password redacted", report.contains("mysecret"))
        assertFalse("state URL credential redacted", report.contains("pass123"))
        assertTrue(report.contains("Subject: xiaonuo-board: [v1.1.18] test"))
        assertTrue(report.contains("Project: xiaonuo-board"))
        assertTrue(report.contains("<redacted>"))

        // Crash recorder also redacts it.
        val crashFile = File(tempDir, "diag/last_crash.txt")
        CrashLogRecorder.recordCrash(
            crashFile = crashFile,
            threadName = "main",
            throwable = RuntimeException("boom api_key=$secret"),
            ringBuffer = ring,
            nowWallMs = 1_700_000_001_000L,
            zone = ZoneOffset.UTC,
        )
        val written = crashFile.readText(Charsets.UTF_8)
        assertFalse("crash file must redact throwable & ring secret", written.contains(secret))
        assertTrue(written.contains("<redacted>"))
    }

    @Test
    fun crashLogRecorderEnforces32KiBCapAnd30MinWindowAndLazy24hPurge() {
        val crashFile = File(tempDir, "diag/last_crash.txt")
        assertFalse("no file created before crash", crashFile.exists())
        assertNull(CrashLogRecorder.readRecentCrash(crashFile))

        val ring = DiagRingBuffer.create(capacity = 60, wallClockMs = { 1_700_000_000_000L })
        val bigLine = "entry-" + "Z".repeat(1200)
        repeat(50) { i -> ring.log("DRAW", "$i $bigLine") }

        val recorded = CrashLogRecorder.recordCrash(
            crashFile = crashFile,
            threadName = "RenderThread",
            throwable = IllegalStateException("fatal error " + "E".repeat(5_000)),
            ringBuffer = ring,
            nowWallMs = 1_700_000_000_000L,
            zone = ZoneOffset.UTC,
        )
        assertTrue(crashFile.isFile)
        assertTrue(
            "crash file UTF-8 bytes <= 32 KiB: ${crashFile.length()}",
            crashFile.length() <= CrashLogRecorder.MAX_CRASH_BYTES,
        )
        assertEquals(recorded, crashFile.readText(Charsets.UTF_8))

        val mtime = crashFile.lastModified()
        // Within 30 minutes -> included.
        assertNotNull(CrashLogRecorder.readRecentCrash(crashFile, nowWallMs = mtime + 29L * 60_000L))
        // Older than 30 minutes -> excluded, file still kept until 24 h.
        assertNull(CrashLogRecorder.readRecentCrash(crashFile, nowWallMs = mtime + 31L * 60_000L))
        assertTrue(crashFile.isFile)
        // Older than 24 hours -> lazily purged.
        assertNull(CrashLogRecorder.readRecentCrash(crashFile, nowWallMs = mtime + 25L * 60L * 60_000L))
        assertFalse("stale >24h crash file deleted", crashFile.exists())
    }

    @Test
    fun feedbackReportEnforces192KiBNewestPreservingTruncationAndCrashInclusion() {
        var wall = 1_700_000_000_000L
        val ring = DiagRingBuffer.create(
            capacity = 2000,
            maxBytes = 256 * 1024,
            wallClockMs = { wall },
        )
        for (i in 1..600) {
            ring.log("STROKE", "seq=$i " + "S".repeat(320))
            wall += 100L
        }
        val sysLines = (1..400).map { i ->
            "11-14 22:13:20.000  1234  1234 I Xiaonuo: sys=$i " + "L".repeat(250)
        }
        val crashText = "# thread: main\njava.lang.RuntimeException: previous-crash-marker"

        val report = DiagLogExporter.buildRecentFeedbackReport(
            settings = AppSettings(),
            subject = "xiaonuo-board: [v1.1.18] lag on canvas",
            userTitle = "lag on canvas",
            userDetails = "stylus stutter",
            versionName = "1.1.18",
            versionCode = 21,
            deviceInfo = sampleDevice(),
            ringBuffer = ring,
            stateSnapshot = mapOf("canvas" to "1200x1600"),
            booxSummary = "BOOX Tab Ultra C",
            crashText = crashText,
            systemLogLines = sysLines,
            nowMillis = wall + 1_000L,
            zone = ZoneOffset.UTC,
        )

        val bytes = report.toByteArray(Charsets.UTF_8).size
        assertTrue("report size $bytes must be <= 192 KiB", bytes <= DiagLogExporter.MAX_FEEDBACK_REPORT_BYTES)
        assertTrue("header preserved", report.contains("Subject: xiaonuo-board: [v1.1.18] lag on canvas"))
        assertTrue("Project line preserved", report.contains("Project: xiaonuo-board"))
        assertTrue("crash section included", report.contains("=== [PREVIOUS CRASH] ===") && report.contains("previous-crash-marker"))
        assertTrue("newest ring entry preserved", report.contains("seq=600 "))
        assertTrue("newest system log entry preserved", report.contains("sys=400 "))
        assertTrue("truncation marker present", report.contains("# \u2026 truncated "))

        // File naming contract.
        val utc = TimeZone.getTimeZone("UTC")
        assertEquals(
            "xiaonuo-board-android-diag-20261122-005854.txt",
            DiagLogExporter.feedbackLogFileName(1_795_309_134_000L, utc),
        )
    }

    @Test
    fun logcatReaderHandlesOver64KiBDrainWatchdogTimeoutAndJan1Rollover() {
        // 1. Jan-1 rollover + 10-min cutoff + continuation lines + redaction.
        val jan1Now = LocalDateTime.of(2027, 1, 1, 0, 2, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val rawLines = listOf(
            "--------- beginning of main",
            "12-31 23:40:00.000  1000  1000 I Tag: too old from Dec 31",
            "    at dropped.StackFrame(Dropped.java:1)",
            "12-31 23:58:00.000  1000  1000 E Tag: kept across Jan 1 password=dec31secret",
            "    at kept.StackFrame(Kept.java:42)",
            "01-01 00:01:30.500  1000  1000 I Tag: kept on Jan 1",
        )
        val filtered = AndroidLogcatReader.filterThreadtimeLines(
            rawLines = rawLines,
            nowMs = jan1Now,
            windowMs = 600_000L,
            zone = ZoneOffset.UTC,
        )
        assertEquals(3, filtered.size)
        assertTrue(filtered[0].contains("kept across Jan 1 password=<redacted>"))
        assertFalse(filtered[0].contains("dec31secret"))
        assertEquals("    at kept.StackFrame(Kept.java:42)", filtered[1])
        assertTrue(filtered[2].contains("kept on Jan 1"))

        // 2. Drain >100 KiB stdout before waitFor (no pipe deadlock) & caps to 64 KiB newest-preserving.
        val bigPayload = buildString {
            for (i in 1..450) {
                append("01-01 00:01:59.").append(String.format("%03d", i % 1000))
                append("  1000  1000 I Tag: line=$i ").append("A".repeat(220)).append('\n')
            }
        }
        assertTrue("fixture > 64 KiB", bigPayload.toByteArray(Charsets.UTF_8).size > 96 * 1024)
        var capturedCmd: List<String>? = null
        val bigReader = AndroidLogcatReader(
            processFactory = { cmd ->
                capturedCmd = cmd
                FakeProcess(bigPayload.toByteArray(Charsets.UTF_8))
            },
            clockMs = { jan1Now },
            zone = ZoneOffset.UTC,
        )
        val drained = bigReader.readRecent(pid = 4242, windowMs = 600_000L, maxLines = 500, timeoutMs = 2_000L)
        assertEquals(listOf("logcat", "-d", "-v", "threadtime", "--pid=4242", "-t", "500"), capturedCmd)
        assertTrue("kept newest line", drained.last().contains("line=450 "))
        val drainedBytes = drained.sumOf { it.toByteArray(Charsets.UTF_8).size + 1 }
        assertTrue("capped <= 64 KiB: $drainedBytes", drainedBytes <= 64 * 1024)

        // 3. Hanging process is forcefully terminated by watchdog.
        val destroyed = AtomicBoolean(false)
        val hangReader = AndroidLogcatReader(
            processFactory = { HangingFakeProcess(destroyed) },
            clockMs = { jan1Now },
            zone = ZoneOffset.UTC,
        )
        val start = System.nanoTime()
        val result = hangReader.readRecent(pid = 4242, timeoutMs = 150L)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        assertTrue("watchdog called destroyForcibly()", destroyed.get())
        assertTrue("returned promptly after timeout ($elapsedMs ms)", elapsedMs < 2_000L)
        assertTrue(result.isEmpty())
    }

    @Test
    fun geminiClientRecordsRedactedAiBreadcrumbsWithoutLeakingKey() {
        DiagLog.clear()
        val server = MockWebServer()
        server.start()
        try {
            val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"image/png","data":"${Base64.getEncoder().encodeToString(png)}"}}]}}]}""",
                ),
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"name":"models/m","displayName":"Nano"}"""),
            )
            val secretKey = "AIzaSyGeminiClientSecret01234567890"
            val client = GeminiImageClient({ GeminiConfig(apiKey = secretKey, baseUrl = server.url("/").toString()) })
            client.generate("draw a bunny")
            client.testConnectivity()

            val entries = DiagLog.formatEntries()
            assertTrue("AI generate breadcrumb recorded", entries.contains("AI") && entries.contains("generate ok"))
            assertTrue("AI ping breadcrumb recorded", entries.contains("ping ok"))
            assertFalse("API key must NEVER enter DiagLog", entries.contains(secretKey))
        } finally {
            server.shutdown()
        }
    }

    private fun sampleDevice() = DiagLogExporter.DeviceInfo(
        manufacturer = "ONYX",
        brand = "BOOX",
        model = "Tab Ultra C",
        device = "TabUltraC",
        sdkInt = 30,
        androidRelease = "11",
        abis = "arm64-v8a",
        locale = "en-US",
    )

    private class FakeProcess(bytes: ByteArray) : Process() {
        private val input = ByteArrayInputStream(bytes)
        private val err = ByteArrayInputStream(ByteArray(0))
        private val out = ByteArrayOutputStream()

        override fun getOutputStream(): OutputStream = out
        override fun getInputStream(): InputStream = input
        override fun getErrorStream(): InputStream = err
        override fun waitFor(): Int = 0
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = true
        override fun exitValue(): Int = 0
        override fun destroy() {}
        override fun destroyForcibly(): Process = this
    }

    private class HangingFakeProcess(private val destroyed: AtomicBoolean) : Process() {
        private val pipeOut = PipedOutputStream()
        private val pipeIn = PipedInputStream(pipeOut)
        private val err = ByteArrayInputStream(ByteArray(0))
        private val out = ByteArrayOutputStream()
        private val latch = CountDownLatch(1)

        override fun getOutputStream(): OutputStream = out
        override fun getInputStream(): InputStream = pipeIn
        override fun getErrorStream(): InputStream = err
        override fun waitFor(): Int {
            latch.await()
            return 137
        }
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = latch.await(timeout, unit)
        override fun exitValue(): Int = if (destroyed.get()) 137 else throw IllegalThreadStateException()
        override fun destroy() { destroyForcibly() }
        override fun destroyForcibly(): Process {
            destroyed.set(true)
            runCatching { pipeOut.close() }
            latch.countDown()
            return this
        }
    }
}
