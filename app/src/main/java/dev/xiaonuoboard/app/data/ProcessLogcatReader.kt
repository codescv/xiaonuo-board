package dev.xiaonuoboard.app.data

import java.io.BufferedReader
import java.io.InputStreamReader
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Pure-JVM abstraction for collecting recent per-PID Android `logcat` lines so JVM unit tests
 * never invoke `Runtime.exec`.
 */
interface ProcessLogcatReader {
    fun readRecent(
        pid: Int,
        windowMs: Long = DEFAULT_WINDOW_MS,
        maxLines: Int = DEFAULT_MAX_LINES,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): List<String>

    companion object {
        const val DEFAULT_WINDOW_MS = 600_000L
        const val DEFAULT_MAX_LINES = 500
        const val DEFAULT_TIMEOUT_MS = 2_000L
        const val DEFAULT_MAX_BYTES = 64 * 1024
    }
}

/**
 * Deadlock-free `logcat -d -v threadtime --pid=<pid> -t <maxLines>` collector.
 *
 * - Always drains `process.inputStream` continuously BEFORE calling `process.waitFor(...)` to avoid
 *   the 64 KiB OS pipe-buffer deadlock when `logcat` output exceeds pipe capacity.
 * - Runs a separate daemon watchdog that invokes `process.destroyForcibly()` at [timeoutMs] (2 s).
 * - Parses `threadtime` (`MM-dd HH:mm:ss.SSS`) timestamps with Dec 31 → Jan 1 rollover handling,
 *   retains continuation lines following a kept entry, redacts secrets, and caps UTF-8 output to
 *   [maxBytes] (preserving newest lines).
 */
class AndroidLogcatReader(
    private val processFactory: (List<String>) -> Process = { cmd ->
        ProcessBuilder(cmd).redirectErrorStream(true).start()
    },
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val maxBytes: Int = ProcessLogcatReader.DEFAULT_MAX_BYTES,
) : ProcessLogcatReader {

    override fun readRecent(
        pid: Int,
        windowMs: Long,
        maxLines: Int,
        timeoutMs: Long,
    ): List<String> {
        if (pid <= 0 || maxLines <= 0) return emptyList()
        val cmd = listOf(
            "logcat",
            "-d",
            "-v",
            "threadtime",
            "--pid=$pid",
            "-t",
            maxLines.toString(),
        )
        val process = runCatching { processFactory(cmd) }.getOrNull() ?: return emptyList()
        val effectiveTimeoutMs = timeoutMs.coerceAtLeast(1L)
        val startNanos = System.nanoTime()
        val finished = CountDownLatch(1)
        val watchdog = Thread({
            if (!finished.await(effectiveTimeoutMs, TimeUnit.MILLISECONDS)) {
                runCatching { process.destroyForcibly() }
            }
        }, "xiaonuo-logcat-watchdog").apply {
            isDaemon = true
            start()
        }

        val rawLines = ArrayList<String>(minOf(maxLines, 512))
        val rawLineCap = (maxLines * 4).coerceAtLeast(512)
        try {
            BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                var rawBytes = 0
                while (rawLines.size < rawLineCap && rawBytes < RAW_DRAIN_BYTE_CAP) {
                    val line = reader.readLine() ?: break
                    rawLines += line
                    rawBytes += line.length + 1
                }
            }
            val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
            val remainingMs = (effectiveTimeoutMs - elapsedMs).coerceAtLeast(50L)
            if (!process.waitFor(remainingMs, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
            }
        } catch (_: Throwable) {
            // Degrade gracefully on stream interruption or timeout destruction; keep any drained lines.
        } finally {
            finished.countDown()
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
            runCatching { process.outputStream.close() }
            runCatching { process.destroyForcibly() }
            runCatching { watchdog.interrupt() }
        }

        return filterThreadtimeLines(
            rawLines = rawLines,
            nowMs = clockMs(),
            windowMs = windowMs,
            maxBytes = maxBytes,
            zone = zone,
        )
    }

    companion object {
        private const val RAW_DRAIN_BYTE_CAP = 512 * 1024
        private const val FUTURE_ROLLOVER_THRESHOLD_MS = 24L * 60L * 60L * 1000L

        private val THREADTIME_TS = Regex("""^(\d{2})-(\d{2})\s+(\d{2}):(\d{2}):(\d{2})\.(\d{3})\s+.*""")

        /**
         * Filters raw `logcat -v threadtime` lines to `[nowMs - windowMs, nowMs + 24h]`, handles
         * Dec 31 → Jan 1 year rollover, keeps stack-trace continuation lines immediately after a
         * kept entry, redacts secrets, and caps total UTF-8 bytes to [maxBytes] (newest-preserving).
         */
        fun filterThreadtimeLines(
            rawLines: List<String>,
            nowMs: Long,
            windowMs: Long = ProcessLogcatReader.DEFAULT_WINDOW_MS,
            maxBytes: Int = ProcessLogcatReader.DEFAULT_MAX_BYTES,
            zone: ZoneId = ZoneId.systemDefault(),
        ): List<String> {
            if (rawLines.isEmpty() || maxBytes <= 0) return emptyList()
            val cutoffMs = nowMs - windowMs.coerceAtLeast(0L)
            val nowZoned = Instant.ofEpochMilli(nowMs).atZone(zone)
            val currentYear = nowZoned.year

            val kept = ArrayList<String>(rawLines.size)
            var lastMatchedKept = false

            for (raw in rawLines) {
                if (raw.startsWith("--------- beginning of ")) {
                    lastMatchedKept = false
                    continue
                }
                val match = THREADTIME_TS.matchEntire(raw)
                if (match != null) {
                    val month = match.groupValues[1].toIntOrNull() ?: continue
                    val day = match.groupValues[2].toIntOrNull() ?: continue
                    val hour = match.groupValues[3].toIntOrNull() ?: continue
                    val minute = match.groupValues[4].toIntOrNull() ?: continue
                    val second = match.groupValues[5].toIntOrNull() ?: continue
                    val millis = match.groupValues[6].toIntOrNull() ?: continue
                    val tsMs = resolveThreadtimeEpochMs(
                        currentYear = currentYear,
                        month = month,
                        day = day,
                        hour = hour,
                        minute = minute,
                        second = second,
                        millis = millis,
                        nowMs = nowMs,
                        zone = zone,
                    )
                    if (tsMs != null && tsMs >= cutoffMs && tsMs <= nowMs + FUTURE_ROLLOVER_THRESHOLD_MS) {
                        kept += DiagnosticLogRedactor.redact(raw)
                        lastMatchedKept = true
                    } else {
                        lastMatchedKept = false
                    }
                } else if (lastMatchedKept && raw.isNotEmpty()) {
                    kept += DiagnosticLogRedactor.redact(raw)
                }
            }

            return trimNewestLinesToByteCap(kept, maxBytes)
        }

        private fun resolveThreadtimeEpochMs(
            currentYear: Int,
            month: Int,
            day: Int,
            hour: Int,
            minute: Int,
            second: Int,
            millis: Int,
            nowMs: Long,
            zone: ZoneId,
        ): Long? {
            val nanos = millis * 1_000_000
            val candidate = runCatching {
                LocalDateTime.of(currentYear, month, day, hour, minute, second, nanos)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()

            if (candidate == null) {
                // E.g. Feb 29 logged in a leap year, read after rolling into a non-leap year.
                return runCatching {
                    LocalDateTime.of(currentYear - 1, month, day, hour, minute, second, nanos)
                        .atZone(zone)
                        .toInstant()
                        .toEpochMilli()
                }.getOrNull()
            }

            if (candidate > nowMs + FUTURE_ROLLOVER_THRESHOLD_MS) {
                // Dec 31 → Jan 1 rollover: line is >24h in the future under currentYear.
                return runCatching {
                    LocalDateTime.of(currentYear - 1, month, day, hour, minute, second, nanos)
                        .atZone(zone)
                        .toInstant()
                        .toEpochMilli()
                }.getOrNull()
            }
            return candidate
        }

        private fun trimNewestLinesToByteCap(lines: List<String>, maxBytes: Int): List<String> {
            if (lines.isEmpty()) return emptyList()
            var totalBytes = 0
            var startIdx = lines.size
            for (i in lines.lastIndex downTo 0) {
                val lineBytes = lines[i].toByteArray(Charsets.UTF_8).size + 1
                if (totalBytes + lineBytes > maxBytes) break
                totalBytes += lineBytes
                startIdx = i
            }
            return if (startIdx == 0) lines else lines.subList(startIdx, lines.size)
        }
    }
}
