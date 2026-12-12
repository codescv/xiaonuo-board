package dev.xiaonuoboard.app.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import dev.xiaonuoboard.app.BuildConfig
import dev.xiaonuoboard.app.eink.DiagLog
import dev.xiaonuoboard.app.eink.DiagRingBuffer
import dev.xiaonuoboard.app.eink.OnyxEinkBridge
import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppStrings
import java.io.File
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Settings → Export / Share Diagnostic Log and Agent Feedback recent (~10 min) diagnostic report.
 * Writes the [DiagLog] ring buffer plus a device / app / BOOX status header as a plain-text file.
 * Redaction is applied at export time so hot-path logging stays regex-free.
 */
object DiagLogExporter {
    const val FOLDER = "XiaonuoBoard"
    const val MIME = "text/plain"
    const val RECENT_WINDOW_MS = 10L * 60L * 1000L // 10 minutes
    const val MAX_FEEDBACK_REPORT_BYTES = 192 * 1024 // 192 KiB UTF-8
    const val MAX_CRASH_SECTION_BYTES = 32 * 1024 // 32 KiB
    const val MAX_RING_SECTION_BYTES = 112 * 1024 // 112 KiB
    const val MAX_SYSTEM_SECTION_BYTES = 64 * 1024 // 64 KiB
    private const val MAX_USER_DESCRIPTION_BYTES = 8 * 1024

    data class Result(val location: String, val entries: Int)

    data class DeviceInfo(
        val manufacturer: String,
        val brand: String,
        val model: String,
        val device: String,
        val sdkInt: Int,
        val androidRelease: String,
        val abis: String,
        val locale: String,
    ) {
        companion object {
            fun current(): DeviceInfo = DeviceInfo(
                manufacturer = Build.MANUFACTURER.orEmpty(),
                brand = Build.BRAND.orEmpty(),
                model = Build.MODEL.orEmpty(),
                device = Build.DEVICE.orEmpty(),
                sdkInt = Build.VERSION.SDK_INT,
                androidRelease = Build.VERSION.RELEASE.orEmpty(),
                abis = Build.SUPPORTED_ABIS.orEmpty().joinToString(","),
                locale = Locale.getDefault().toLanguageTag(),
            )
        }
    }

    /** `xiaonuo-diag-YYYYMMDD-HHmmss.txt` (pure; unit-tested). */
    fun fileName(nowMillis: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val f = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).apply { timeZone = zone }
        return "xiaonuo-diag-${f.format(Date(nowMillis))}.txt"
    }

    /** `xiaonuo-board-android-diag-YYYYMMDD-HHmmss.txt` for Agent Feedback email attachments. */
    fun feedbackLogFileName(nowMillis: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val f = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).apply { timeZone = zone }
        return "xiaonuo-board-android-diag-${f.format(Date(nowMillis))}.txt"
    }

    /** Full report text: header (app, device, BOOX, canvas, settings) + all buffered entries (redacted). */
    fun buildReport(settings: AppSettings, nowMillis: Long = System.currentTimeMillis()): String = buildString {
        val wall = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(nowMillis))
        append("=== XiaonuoBoard diagnostic log ===\n")
        append("exported: ").append(wall).append(" | monotonicNow=").append(DiagLog.nowMs()).append("ms\n")
        append("app: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(") ")
            .append(BuildConfig.BUILD_TYPE).append('\n')
        append("device: manufacturer=").append(Build.MANUFACTURER).append(" brand=").append(Build.BRAND)
            .append(" model=").append(Build.MODEL).append(" device=").append(Build.DEVICE)
            .append(" board=").append(Build.BOARD).append(" hardware=").append(Build.HARDWARE).append('\n')
        append("android: sdk=").append(Build.VERSION.SDK_INT).append(" release=").append(Build.VERSION.RELEASE)
            .append(" abis=").append(Build.SUPPORTED_ABIS.orEmpty().joinToString(",")).append('\n')
        append("boox: ").append(OnyxEinkBridge.diagSummary()).append('\n')
        append("settings: language=").append(settings.language.storageKey)
            .append(" einkMode=").append(settings.einkMode.name)
            .append(" booxSdkMode=").append(settings.booxSdkMode.name)
            .append(" stylusOnly=").append(settings.stylusOnly)
            .append(" stayInsideLines=").append(settings.stayInsideLines).append(" ghostUnderlay=").append(settings.ghostUnderlay)
            .append('\n')
        val state = DiagLog.stateSnapshot()
        if (state.isNotEmpty()) {
            append("state:\n")
            state.forEach { (k, v) -> append("  ").append(k).append(": ").append(DiagnosticLogRedactor.redact(v)).append('\n') }
        }
        append("log: entries=").append(DiagLog.count).append(" capacity=").append(DiagLog.capacity)
            .append(" dropped=").append(DiagLog.dropped).append(" (columns: monotonicMs +deltaMs TAG message)\n")
        append("==========================================\n")
        append(DiagnosticLogRedactor.redact(DiagLog.formatEntries()))
    }

    /**
     * Builds the unified self-contained Agent Feedback diagnostic report covering the last ~10 min:
     * header + user report (always preserved), optional ≤30m `[PREVIOUS CRASH]` (≤32 KiB),
     * `[APP RING BUFFER — last 10m]` (priority ≤112 KiB, newest-preserving truncation), and
     * `[SYSTEM LOG — last 10m]` (remaining budget, ≤64 KiB). Total UTF-8 size is strictly ≤ [maxTotalBytes]
     * (default 192 KiB). All content is redacted via [DiagnosticLogRedactor].
     */
    fun buildRecentFeedbackReport(
        settings: AppSettings,
        subject: String,
        userTitle: String = "",
        userDetails: String = "",
        versionName: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE,
        deviceInfo: DeviceInfo = DeviceInfo.current(),
        ringBuffer: DiagRingBuffer = DiagLog.ringBuffer(),
        stateSnapshot: Map<String, String> = DiagLog.stateSnapshot(),
        booxSummary: String = OnyxEinkBridge.diagSummary(),
        crashText: String? = null,
        systemLogLines: List<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
        uptimeMs: Long = DiagLog.nowMs(),
        zone: ZoneId = ZoneId.systemDefault(),
        windowMs: Long = RECENT_WINDOW_MS,
        maxTotalBytes: Int = MAX_FEEDBACK_REPORT_BYTES,
    ): String {
        val recentEntries = ringBuffer.snapshotRecent(windowMs = windowMs, nowWallMs = nowMillis)
        val cleanSubject = DiagnosticLogRedactor.redact(subject.replace(Regex("[\\r\\n]+"), " ").trim())
        val cleanTitle = DiagnosticLogRedactor.redact(userTitle.replace(Regex("[\\r\\n]+"), " ").trim())
        val cleanDetails = CrashLogRecorder.truncateUtf8Head(
            DiagnosticLogRedactor.redact(userDetails.replace("\r\n", "\n").replace('\r', '\n').trim()),
            MAX_USER_DESCRIPTION_BYTES,
        )

        val header = buildString {
            append("# XiaonuoBoard Diagnostic Log\n")
            if (cleanSubject.isNotEmpty()) {
                append("Subject: ").append(cleanSubject).append('\n')
            }
            append("Project: xiaonuo-board\n")
            if (cleanTitle.isNotEmpty()) {
                append("User Title: ").append(cleanTitle).append('\n')
            }
            if (cleanDetails.isNotEmpty()) {
                append("User Description:\n").append(cleanDetails).append('\n')
            }
            append("# generated: ").append(DiagnosticLogRedactor.formatIsoTimestamp(nowMillis, zone)).append('\n')
            append("# app: ").append(versionName).append(" (").append(versionCode).append(")\n")
            append("# os: Android ").append(deviceInfo.androidRelease).append(" (API ").append(deviceInfo.sdkInt).append(")\n")
            append("# device: ").append(deviceInfo.manufacturer).append(' ').append(deviceInfo.model)
                .append(" (").append(deviceInfo.device).append(", abis=").append(deviceInfo.abis).append(")\n")
            append("# locale: ").append(deviceInfo.locale).append(" | ui=").append(settings.language.storageKey).append('\n')
            append("# uptime: ").append(uptimeMs).append("ms\n")
            append("# window: ").append(windowMs / 60_000L).append("m\n")
            append("# ring: entries=").append(recentEntries.size)
                .append(" buffered=").append(ringBuffer.count)
                .append(" dropped=").append(ringBuffer.dropped).append('\n')
            append("# boox: ").append(DiagnosticLogRedactor.redact(booxSummary)).append('\n')
            append("# settings: einkMode=").append(settings.einkMode.name)
                .append(" booxSdkMode=").append(settings.booxSdkMode.name)
                .append(" stylusOnly=").append(settings.stylusOnly)
                .append(" stayInsideLines=").append(settings.stayInsideLines)
                .append(" ghostUnderlay=").append(settings.ghostUnderlay)
                .append(" model=").append(DiagnosticLogRedactor.redact(settings.model)).append('\n')
            if (stateSnapshot.isNotEmpty()) {
                append("# state:\n")
                stateSnapshot.forEach { (k, v) ->
                    append("  ").append(k).append(": ").append(DiagnosticLogRedactor.redact(v)).append('\n')
                }
            }
        }

        val out = StringBuilder(minOf(maxTotalBytes, 32 * 1024))
        val boundedHeader = if (utf8Size(header) <= maxTotalBytes) {
            header
        } else {
            CrashLogRecorder.truncateUtf8Head(header, maxTotalBytes)
        }
        out.append(boundedHeader)
        var usedBytes = utf8Size(boundedHeader)

        // 2. [PREVIOUS CRASH] (up to 32 KiB, preserved when present and recent <= 30 min)
        val cleanCrash = crashText?.trimEnd()?.takeIf { it.isNotBlank() }
        if (cleanCrash != null) {
            val heading = "\n=== [PREVIOUS CRASH] ===\n"
            val headingBytes = utf8Size(heading)
            val avail = minOf(MAX_CRASH_SECTION_BYTES, maxTotalBytes - usedBytes - headingBytes - 1)
            if (avail > 0) {
                val redactedCrash = CrashLogRecorder.truncateUtf8Head(DiagnosticLogRedactor.redact(cleanCrash), avail)
                val section = heading + redactedCrash + "\n"
                out.append(section)
                usedBytes += utf8Size(section)
            }
        }

        // 3. [APP RING BUFFER — last 10m] (priority budget up to 112 KiB)
        run {
            val heading = "\n=== [APP RING BUFFER — last 10m] ===\n"
            val headingBytes = utf8Size(heading)
            val avail = minOf(MAX_RING_SECTION_BYTES, maxTotalBytes - usedBytes - headingBytes)
            if (avail > 0) {
                val rawBody = if (recentEntries.isEmpty()) {
                    "(no entries in last 10m)\n"
                } else {
                    buildString(recentEntries.size * 80) {
                        for (e in recentEntries) {
                            append(DiagnosticLogRedactor.formatLine(e.wallTimeMs, e.tag, e.msg, zone)).append('\n')
                        }
                    }
                }
                val body = truncateNewestPreservingUtf8(rawBody, avail)
                val section = heading + body
                out.append(section)
                usedBytes += utf8Size(section)
            }
        }

        // 4. [SYSTEM LOG — last 10m] (remaining budget, max 64 KiB)
        run {
            val heading = "\n=== [SYSTEM LOG — last 10m] ===\n"
            val headingBytes = utf8Size(heading)
            val avail = minOf(MAX_SYSTEM_SECTION_BYTES, maxTotalBytes - usedBytes - headingBytes)
            if (avail > 0) {
                val rawBody = if (systemLogLines.isEmpty()) {
                    "(no system log entries in last 10m)\n"
                } else {
                    buildString(systemLogLines.size * 96) {
                        for (line in systemLogLines) {
                            append(DiagnosticLogRedactor.redact(line)).append('\n')
                        }
                    }
                }
                val body = truncateNewestPreservingUtf8(rawBody, avail)
                val section = heading + body
                out.append(section)
                usedBytes += utf8Size(section)
            }
        }

        return out.toString()
    }

    /**
     * Truncates [content] to at most [maxBytes] UTF-8 bytes, preserving the **newest** trailing
     * lines at clean newline boundaries and prepending `# … truncated <N> earlier bytes …\n`.
     */
    fun truncateNewestPreservingUtf8(content: String, maxBytes: Int): String {
        if (maxBytes <= 0 || content.isEmpty()) return ""
        val totalBytes = utf8Size(content)
        if (totalBytes <= maxBytes) return content

        val normalized = if (content.endsWith('\n')) content else "$content\n"
        val normalizedTotal = utf8Size(normalized)
        if (normalizedTotal <= maxBytes) return normalized

        // Split into lines keeping each line's trailing '\n'.
        val lines = ArrayList<String>()
        var lineStart = 0
        while (lineStart < normalized.length) {
            val nl = normalized.indexOf('\n', lineStart)
            val end = if (nl >= 0) nl + 1 else normalized.length
            lines += normalized.substring(lineStart, end)
            lineStart = end
        }

        val lineByteSizes = IntArray(lines.size) { utf8Size(lines[it]) }
        var keptBytes = 0
        var firstKeptIdx = lines.size
        for (i in lines.lastIndex downTo 0) {
            val candidateKept = keptBytes + lineByteSizes[i]
            val candidateDropped = (normalizedTotal - candidateKept).coerceAtLeast(0)
            val markerBytes = if (candidateDropped > 0) utf8Size(truncationMarker(candidateDropped)) else 0
            if (markerBytes + candidateKept > maxBytes) break
            keptBytes = candidateKept
            firstKeptIdx = i
        }

        if (firstKeptIdx < lines.size) {
            val droppedBytes = (normalizedTotal - keptBytes).coerceAtLeast(0)
            val sb = StringBuilder(maxBytes)
            if (droppedBytes > 0) sb.append(truncationMarker(droppedBytes))
            for (i in firstKeptIdx until lines.size) {
                sb.append(lines[i])
            }
            return sb.toString()
        }

        // Single newest line alone exceeds budget: keep marker + UTF-8 safe tail of newest line.
        val lastLine = lines.last()
        val lastBytes = lineByteSizes.last()
        val approxMarker = truncationMarker(normalizedTotal)
        val markerSize = utf8Size(approxMarker)
        if (markerSize >= maxBytes) {
            return utf8Tail(approxMarker, maxBytes)
        }
        val tailBudget = maxBytes - markerSize
        val tail = utf8Tail(lastLine, tailBudget)
        val dropped = (normalizedTotal - utf8Size(tail)).coerceAtLeast(0)
        val marker = truncationMarker(dropped)
        val combined = marker + tail
        return if (utf8Size(combined) <= maxBytes) combined else utf8Tail(combined, maxBytes)
    }

    private fun truncationMarker(droppedBytes: Int): String =
        "# \u2026 truncated $droppedBytes earlier bytes \u2026\n"

    private fun utf8Size(s: String): Int = s.toByteArray(Charsets.UTF_8).size

    private fun utf8Tail(s: String, maxBytes: Int): String {
        if (maxBytes <= 0 || s.isEmpty()) return ""
        var bytes = 0
        var i = s.length
        while (i > 0) {
            val low = s[i - 1].code
            val charUnits: Int
            val charBytes: Int
            if (low < 0x80) {
                charUnits = 1; charBytes = 1
            } else if (low < 0x800) {
                charUnits = 1; charBytes = 2
            } else if (low in 0xDC00..0xDFFF && i - 2 >= 0 && s[i - 2].code in 0xD800..0xDBFF) {
                charUnits = 2; charBytes = 4
            } else {
                charUnits = 1; charBytes = 3
            }
            if (bytes + charBytes > maxBytes) break
            bytes += charBytes
            i -= charUnits
        }
        return s.substring(i)
    }

    /** Saves the report to `Download/XiaonuoBoard/` (or the app's external Downloads dir on API < 29). */
    fun saveToDownloads(context: Context, settings: AppSettings, strings: AppStrings = AppI18n.strings()): Result {
        val now = System.currentTimeMillis()
        val name = fileName(now)
        val bytes = buildReport(settings, now).toByteArray(Charsets.UTF_8)
        val entries = DiagLog.count
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, MIME)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException(strings.diagCreateFileFailed)
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IllegalStateException(strings.diagWriteFailed)
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            return Result("${Environment.DIRECTORY_DOWNLOADS}/$FOLDER/$name", entries)
        }
        // API 26–28: app-specific external storage needs no permission (removed with the app).
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(context.filesDir, "downloads")
        val dir = File(base, FOLDER).apply { mkdirs() }
        val file = File(dir, name)
        file.writeBytes(bytes)
        return Result(file.absolutePath, entries)
    }

    /** Writes the report into the cache and returns a chooser for `ACTION_SEND` (text/plain). */
    fun shareIntent(context: Context, settings: AppSettings, strings: AppStrings = AppI18n.strings()): Pair<Intent, Result> {
        val now = System.currentTimeMillis()
        val dir = File(context.cacheDir, "diag").apply { mkdirs() }
        // Keep only the latest shared copy.
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, fileName(now))
        file.writeText(buildReport(settings, now), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, strings.diagShareChooserTitle).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return chooser to Result(file.name, DiagLog.count)
    }
}
