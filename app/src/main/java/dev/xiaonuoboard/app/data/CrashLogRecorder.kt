package dev.xiaonuoboard.app.data

import android.content.Context
import dev.xiaonuoboard.app.eink.DiagRingBuffer
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight crash-only diagnostic persistence.
 *
 * - Writes strictly 0 bytes during startup and normal operation (no directories or files touched
 *   until an uncaught exception actually occurs).
 * - On uncaught exception: formats ISO-8601 timestamp, thread name, stack trace, and the last 40
 *   ring-buffer entries; redacts secrets; caps UTF-8 size to ≤ 32 KiB; writes synchronously to
 *   `<filesDir>/diag/last_crash.txt`; and always chains to the previous handler in `finally`.
 * - Consumption: included in feedback logs only when `now - mtime <= 30 min`; files older than 24 h
 *   are cleaned lazily during export.
 */
object CrashLogRecorder {
    const val DIAG_DIR_NAME = "diag"
    const val CRASH_FILE_NAME = "last_crash.txt"
    const val MAX_CRASH_BYTES = 32 * 1024
    const val MAX_RING_TAIL_ENTRIES = 40
    const val CRASH_INCLUDE_MAX_AGE_MS = 30L * 60L * 1000L // 30 minutes
    const val CRASH_PURGE_AGE_MS = 24L * 60L * 60L * 1000L // 24 hours

    private val installed = AtomicBoolean(false)

    fun crashFile(context: Context): File =
        File(File(context.applicationContext.filesDir, DIAG_DIR_NAME), CRASH_FILE_NAME)

    /**
     * Installs the uncaught exception handler at most once per process. Does not create any files
     * or directories on disk.
     */
    fun install(appContext: Context, ringBuffer: DiagRingBuffer) {
        if (!installed.compareAndSet(false, true)) return
        val targetFile = crashFile(appContext)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                runCatching {
                    recordCrash(
                        crashFile = targetFile,
                        threadName = thread.name,
                        throwable = throwable,
                        ringBuffer = ringBuffer,
                    )
                }
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    /** Formats, redacts, caps to ≤ 32 KiB UTF-8, and writes a crash report to [crashFile]. */
    fun recordCrash(
        crashFile: File,
        threadName: String,
        throwable: Throwable,
        ringBuffer: DiagRingBuffer,
        nowWallMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val raw = buildCrashReport(threadName, throwable, ringBuffer, nowWallMs, zone)
        val redacted = DiagnosticLogRedactor.redact(raw)
        val bounded = truncateUtf8Head(redacted, MAX_CRASH_BYTES)
        crashFile.parentFile?.mkdirs()
        crashFile.writeText(bounded, Charsets.UTF_8)
        return bounded
    }

    internal fun buildCrashReport(
        threadName: String,
        throwable: Throwable,
        ringBuffer: DiagRingBuffer,
        nowWallMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = buildString {
        append("# timestamp: ").append(DiagnosticLogRedactor.formatIsoTimestamp(nowWallMs, zone)).append('\n')
        append("# thread: ").append(threadName).append('\n')
        append(stackTraceString(throwable).trimEnd()).append('\n')
        val tail = ringBuffer.snapshotTail(MAX_RING_TAIL_ENTRIES)
        if (tail.isNotEmpty()) {
            append("\n# last ").append(tail.size).append(" ring entries:\n")
            for (entry in tail) {
                append(DiagnosticLogRedactor.formatLine(entry.wallTimeMs, entry.tag, entry.msg, zone)).append('\n')
            }
        }
    }

    /**
     * Reads [crashFile] if it exists and was modified within [maxAgeMs] (default 30 min).
     * Lazily deletes files older than [stalePurgeAgeMs] (default 24 h). Defensively re-redacts
     * and enforces the 32 KiB UTF-8 cap.
     */
    fun readRecentCrash(
        crashFile: File,
        nowWallMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = CRASH_INCLUDE_MAX_AGE_MS,
        stalePurgeAgeMs: Long = CRASH_PURGE_AGE_MS,
    ): String? {
        if (!crashFile.isFile) return null
        val ageMs = nowWallMs - crashFile.lastModified()
        if (ageMs > stalePurgeAgeMs) {
            runCatching { crashFile.delete() }
            return null
        }
        if (ageMs > maxAgeMs) return null
        val text = runCatching { crashFile.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        if (text.isBlank()) return null
        val redacted = DiagnosticLogRedactor.redact(text)
        return truncateUtf8Head(redacted, MAX_CRASH_BYTES)
    }

    private fun stackTraceString(t: Throwable): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        t.printStackTrace(pw)
        pw.flush()
        return sw.toString()
    }

    internal fun truncateUtf8Head(s: String, maxBytes: Int): String {
        if (maxBytes <= 0 || s.isEmpty()) return ""
        val utf8 = s.toByteArray(Charsets.UTF_8)
        if (utf8.size <= maxBytes) return s
        val marker = "\n# … truncated …\n"
        val markerBytes = marker.toByteArray(Charsets.UTF_8).size
        val budget = (maxBytes - markerBytes).coerceAtLeast(0)
        var bytes = 0
        var i = 0
        val n = s.length
        while (i < n) {
            val c = s[i].code
            val charUnits: Int
            val charBytes: Int
            if (c < 0x80) {
                charUnits = 1; charBytes = 1
            } else if (c < 0x800) {
                charUnits = 1; charBytes = 2
            } else if (c in 0xD800..0xDBFF && i + 1 < n && s[i + 1].code in 0xDC00..0xDFFF) {
                charUnits = 2; charBytes = 4
            } else {
                charUnits = 1; charBytes = 3
            }
            if (bytes + charBytes > budget) break
            bytes += charBytes
            i += charUnits
        }
        val prefix = s.substring(0, i)
        val lastNl = prefix.lastIndexOf('\n')
        val clean = if (lastNl > 0) prefix.substring(0, lastNl) else prefix
        val out = clean + marker
        return if (out.toByteArray(Charsets.UTF_8).size <= maxBytes) out else prefix
    }
}
