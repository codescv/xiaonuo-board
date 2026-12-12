package dev.xiaonuoboard.app.feedback

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import dev.xiaonuoboard.app.BuildConfig
import dev.xiaonuoboard.app.data.AndroidLogcatReader
import dev.xiaonuoboard.app.data.AppSettings
import dev.xiaonuoboard.app.data.CrashLogRecorder
import dev.xiaonuoboard.app.data.DiagLogExporter
import dev.xiaonuoboard.app.data.ProcessLogcatReader
import dev.xiaonuoboard.app.eink.DiagLog
import dev.xiaonuoboard.app.eink.OnyxEinkBridge
import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppStrings
import java.io.File
import java.io.IOException

/** A staged feedback attachment inside `cacheDir/feedback/` exposed via [FileProvider]. */
data class StagedFeedbackAttachment(
    val file: File,
    val contentUri: Uri,
    val displayName: String,
    val mimeType: String,
)

/** Prepared feedback dispatch ready to launch on the main thread. */
data class PreparedFeedbackDispatch(
    val payload: AgentFeedbackPayload,
    val attachments: List<StagedFeedbackAttachment>,
)

sealed interface FeedbackLaunchResult {
    data object Launched : FeedbackLaunchResult
    data class Failed(val message: String) : FeedbackLaunchResult
}

/**
 * Stages optional feedback screenshots and ~10-minute diagnostic logs into `cacheDir/feedback/`
 * (preserving sibling staged files; purging only entries older than 24 h) and launches the email
 * compose intent across 0, 1, or 2+ attachments via [FeedbackEmailTargetResolver].
 */
object AgentFeedbackLauncher {
    const val FEEDBACK_CACHE_DIR = "feedback"
    const val STALE_CACHE_MAX_AGE_MS = 24L * 60L * 60L * 1000L // 24 hours
    private const val MAX_IMAGE_BYTES = 20L * 1024L * 1024L

    fun feedbackDir(context: Context): File = File(context.cacheDir, FEEDBACK_CACHE_DIR)

    /** Purges only files older than [maxAgeMs] (default 24 h) — never wipes sibling staged files. */
    fun purgeStaleFeedbackFiles(
        dir: File,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = STALE_CACHE_MAX_AGE_MS,
    ) {
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { f ->
            if (nowMs - f.lastModified() > maxAgeMs) {
                runCatching { f.deleteRecursively() }
            }
        }
    }

    fun queryDisplayName(context: Context, uri: Uri): String? {
        val fromResolver = runCatching {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
                }
        }.getOrNull()
        return fromResolver?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.takeIf { it.isNotBlank() }
    }

    /**
     * Background-safe preparation: purges >24h cache files, stages optional screenshot + optional
     * ~10-minute diagnostic log into `cacheDir/feedback/` (preserving both sibling files), and
     * builds the formatted feedback payload.
     */
    fun prepare(
        context: Context,
        settings: AppSettings,
        recipientEmail: String,
        summary: String,
        details: String,
        imageUri: Uri? = null,
        imageDisplayName: String? = null,
        includeLogs: Boolean = true,
        strings: AppStrings = AppI18n.strings(),
        logcatReader: ProcessLogcatReader = AndroidLogcatReader(),
        nowMs: Long = System.currentTimeMillis(),
    ): Result<PreparedFeedbackDispatch> {
        val normalizedEmail = AgentFeedbackHelper.normalizeEmail(recipientEmail)
        if (!AgentFeedbackHelper.isValidEmail(normalizedEmail)) {
            return Result.failure(IllegalArgumentException(strings.feedbackEmailInvalid))
        }
        val hasImage = imageUri != null
        if (!AgentFeedbackHelper.hasFeedbackContent(summary, details, hasImage)) {
            return Result.failure(IllegalArgumentException(strings.feedbackContentRequired))
        }

        val dir = feedbackDir(context)
        purgeStaleFeedbackFiles(dir, nowMs)
        if (!dir.exists() && !dir.mkdirs()) {
            return Result.failure(IOException("Unable to create feedback cache directory"))
        }

        val staged = ArrayList<StagedFeedbackAttachment>(2)
        if (imageUri != null) {
            val img = stageImageAttachment(context, dir, imageUri, imageDisplayName, nowMs)
                ?: return Result.failure(IOException(strings.feedbackImageAttachFailed))
            staged += img
        }

        val deviceInfo = DiagLogExporter.DeviceInfo.current()
        val booxSummary = OnyxEinkBridge.diagSummary()
        val subject = AgentFeedbackHelper.formatSubject(
            summary = summary,
            versionName = BuildConfig.VERSION_NAME,
            detailsFallback = details,
            hasImage = hasImage,
            strings = strings,
        )

        if (includeLogs) {
            runCatching {
                val crashText = CrashLogRecorder.readRecentCrash(CrashLogRecorder.crashFile(context), nowMs)
                val systemLines = runCatching {
                    logcatReader.readRecent(pid = Process.myPid())
                }.getOrDefault(emptyList())
                val reportText = DiagLogExporter.buildRecentFeedbackReport(
                    settings = settings,
                    subject = subject,
                    userTitle = summary,
                    userDetails = details,
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE,
                    deviceInfo = deviceInfo,
                    ringBuffer = DiagLog.ringBuffer(),
                    stateSnapshot = DiagLog.stateSnapshot(),
                    booxSummary = booxSummary,
                    crashText = crashText,
                    systemLogLines = systemLines,
                    nowMillis = nowMs,
                )
                stageLogAttachment(context, dir, reportText, nowMs)
            }.getOrNull()?.let { logAttachment ->
                staged += logAttachment
            } ?: run {
                // Degrade gracefully: still allow sending feedback without the log file.
                DiagLog.log(DiagLog.FEEDBACK) { "log staging skipped due to IO error" }
            }
        }

        val metadata = FeedbackMetadata(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            deviceSummary = AgentFeedbackHelper.deviceSummary(deviceInfo),
            booxSummary = booxSummary,
            attachmentNames = staged.map { it.displayName },
        )
        val payload = AgentFeedbackHelper.buildPayload(
            request = AgentFeedbackRequest(
                recipientEmail = normalizedEmail,
                summary = summary,
                details = details,
                versionName = BuildConfig.VERSION_NAME,
                hasImage = hasImage,
                includeLogs = includeLogs,
                metadata = metadata,
            ),
            strings = strings,
        )
        DiagLog.log(DiagLog.FEEDBACK) {
            "prepared attachments=${staged.size} hasImage=$hasImage includeLogs=$includeLogs"
        }
        return Result.success(PreparedFeedbackDispatch(payload = payload, attachments = staged))
    }

    /** Launches the prepared feedback dispatch on the UI thread using the 3-path resolver. */
    fun launch(
        context: Context,
        dispatch: PreparedFeedbackDispatch,
        strings: AppStrings = AppI18n.strings(),
    ): FeedbackLaunchResult {
        val hostActivity = context.findHostActivity()
        val launcher = hostActivity ?: context
        val needNewTask = hostActivity == null

        val pm = context.packageManager
        val mailtoProbe = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        val defaultMailto = runCatching { pm.resolveDefaultActivity(mailtoProbe) }.getOrNull()
        val mailtoActivities = (
            pm.queryActivitiesSafe(mailtoProbe, PackageManager.MATCH_DEFAULT_ONLY) +
                pm.queryActivitiesSafe(mailtoProbe, 0)
            ).distinct()

        val uriByString = dispatch.attachments.associate { it.contentUri.toString() to it.contentUri }
        val attachmentRefs = dispatch.attachments.map {
            FeedbackAttachmentRef(uri = it.contentUri.toString(), mimeType = it.mimeType)
        }

        val specs = FeedbackEmailTargetResolver.planDelivery(
            payload = dispatch.payload,
            attachments = attachmentRefs,
            defaultMailto = defaultMailto,
            mailtoActivities = mailtoActivities,
        ) { pkg, action, mime ->
            val probe = Intent(action).apply {
                type = mime
                setPackage(pkg)
            }
            pm.queryActivitiesSafe(probe, PackageManager.MATCH_DEFAULT_ONLY)
                .ifEmpty { pm.queryActivitiesSafe(probe, 0) }
        }

        for (spec in specs) {
            val uris = spec.streamUris.mapNotNull { uriByString[it] }
            if (spec.grantReadUriPermission && !spec.useChooser && !spec.packageName.isNullOrBlank()) {
                for (uri in uris) {
                    runCatching {
                        context.grantUriPermission(
                            spec.packageName,
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
            }
            val intent = buildAndroidIntent(spec, uris, needNewTask, strings.feedbackChooserTitle)
            if (launcher.tryStartActivity(intent)) {
                DiagLog.log(DiagLog.FEEDBACK) {
                    "launched action=${spec.action} pkg=${spec.packageName ?: "chooser"} uris=${uris.size}"
                }
                return FeedbackLaunchResult.Launched
            }
        }

        DiagLog.log(DiagLog.FEEDBACK) { "launch failed: no email client" }
        return FeedbackLaunchResult.Failed(strings.feedbackNoEmailApp)
    }

    internal fun stageImageAttachment(
        context: Context,
        feedbackDir: File,
        sourceUri: Uri,
        preferredName: String?,
        nowMs: Long,
    ): StagedFeedbackAttachment? = runCatching {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(sourceUri)?.trim()?.lowercase()
        val mimeType = rawMime?.takeIf { it.startsWith("image/") } ?: "image/*"
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        val displayName = AgentFeedbackHelper.sanitizeAttachmentName(
            rawName = preferredName?.takeIf { it.isNotBlank() } ?: queryDisplayName(context, sourceUri),
            extension = extension,
        )
        val target = uniqueFile(feedbackDir, "${nowMs}_$displayName")
        val input = resolver.openInputStream(sourceUri) ?: throw IOException("Unable to open $sourceUri")
        var copied = 0L
        input.use { src ->
            target.outputStream().use { dst ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = src.read(buf)
                    if (n < 0) break
                    copied += n
                    if (copied > MAX_IMAGE_BYTES) {
                        throw IOException("Feedback image exceeds size limit")
                    }
                    dst.write(buf, 0, n)
                }
            }
        }
        if (copied <= 0L) {
            target.delete()
            throw IOException("Empty feedback image")
        }
        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        StagedFeedbackAttachment(
            file = target,
            contentUri = contentUri,
            displayName = displayName,
            mimeType = mimeType,
        )
    }.getOrNull()

    internal fun stageLogAttachment(
        context: Context,
        feedbackDir: File,
        reportText: String,
        nowMs: Long,
    ): StagedFeedbackAttachment? = runCatching {
        val fileName = DiagLogExporter.feedbackLogFileName(nowMs)
        val target = uniqueFile(feedbackDir, fileName)
        target.writeText(reportText, Charsets.UTF_8)
        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        StagedFeedbackAttachment(
            file = target,
            contentUri = contentUri,
            displayName = fileName,
            mimeType = DiagLogExporter.MIME,
        )
    }.getOrNull()

    private fun uniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var suffix = 1
        while (candidate.exists()) {
            candidate = File(dir, "${stem}_$suffix$ext")
            suffix++
        }
        return candidate
    }

    private fun buildAndroidIntent(
        spec: FeedbackEmailIntentSpec,
        uris: List<Uri>,
        needNewTask: Boolean,
        chooserTitle: String,
    ): Intent {
        if (spec.action == FeedbackEmailTargetResolver.ACTION_SENDTO && !spec.mailtoUri.isNullOrBlank()) {
            return Intent(Intent.ACTION_SENDTO, Uri.parse(spec.mailtoUri)).apply {
                if (needNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val base = Intent(spec.action).apply {
            if (!spec.useChooser && !spec.packageName.isNullOrBlank()) {
                val cls = spec.className
                if (!cls.isNullOrBlank()) {
                    component = ComponentName(spec.packageName, cls)
                } else {
                    setPackage(spec.packageName)
                }
            }
            type = spec.mimeType ?: FeedbackEmailTargetResolver.WILDCARD_MIME
            putExtra(Intent.EXTRA_EMAIL, spec.recipients.toTypedArray())
            putExtra(Intent.EXTRA_SUBJECT, spec.subject)
            // Always a plain String (never ArrayList<CharSequence>) for both SEND and SEND_MULTIPLE.
            putExtra(Intent.EXTRA_TEXT, spec.text)
            if (uris.size == 1 && spec.action == FeedbackEmailTargetResolver.ACTION_SEND) {
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newRawUri(spec.clipLabel, uris.first())
            } else if (uris.isNotEmpty() && spec.action == FeedbackEmailTargetResolver.ACTION_SEND_MULTIPLE) {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                val clip = ClipData.newRawUri(spec.clipLabel, uris.first())
                uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                clipData = clip
            }
            if (spec.grantReadUriPermission) {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            // Contract: hasSelector is ALWAYS false — never set selector on typed SEND / SEND_MULTIPLE.
        }

        return if (spec.useChooser) {
            Intent.createChooser(base, chooserTitle).apply {
                if (spec.grantReadUriPermission) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (base.clipData != null) clipData = base.clipData
                if (needNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            base.apply {
                if (needNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    private fun Context.tryStartActivity(intent: Intent): Boolean =
        try {
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }

    private fun PackageManager.resolveDefaultActivity(intent: Intent): ResolvedEmailActivity? {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return info?.toResolvedEmailActivity()
    }

    private fun PackageManager.queryActivitiesSafe(
        intent: Intent,
        flags: Int,
    ): List<ResolvedEmailActivity> = runCatching {
        val infos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            queryIntentActivities(intent, flags)
        }
        infos.mapNotNull { it.toResolvedEmailActivity() }
    }.getOrDefault(emptyList())

    private fun ResolveInfo.toResolvedEmailActivity(): ResolvedEmailActivity? {
        val info = activityInfo ?: return null
        val pkg = info.packageName ?: return null
        val name = info.name ?: return null
        return ResolvedEmailActivity(packageName = pkg, activityName = name)
    }

    private tailrec fun Context.findHostActivity(): Activity? =
        when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findHostActivity()
            else -> null
        }
}
