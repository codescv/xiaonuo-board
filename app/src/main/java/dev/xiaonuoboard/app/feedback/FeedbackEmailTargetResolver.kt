package dev.xiaonuoboard.app.feedback

import java.util.Locale

/** Pure-JVM view of an Android `ResolveInfo.activityInfo` (`packageName` + activity class `name`). */
data class ResolvedEmailActivity(
    val packageName: String,
    val activityName: String,
)

/** An email client's explicit `ACTION_SEND` or `ACTION_SEND_MULTIPLE` compose activity. */
data class EmailComposeTarget(
    val packageName: String,
    val activityName: String,
    val action: String,
    val mimeType: String,
)

/** Attachment reference (URI string + concrete MIME type) for pure-JVM intent planning. */
data class FeedbackAttachmentRef(
    val uri: String,
    val mimeType: String,
)

/**
 * Pure-JVM description of an Android email delivery intent across all 3 paths:
 * - 0 attachments: `ACTION_SENDTO` (`mailto:` URI), fallback `ACTION_SEND` `message/rfc822` chooser.
 * - 1 attachment: explicit `ACTION_SEND` (concrete MIME, no `image/any` clamping), fallback chooser.
 * - 2+ attachments: explicit `ACTION_SEND_MULTIPLE` (common MIME, wildcard when mixed, `EXTRA_TEXT`
 *   as plain `String`, `EXTRA_STREAM` list + `ClipData` covering all URIs), fallback chooser.
 *
 * Invariant: [hasSelector] is ALWAYS `false`.
 */
data class FeedbackEmailIntentSpec(
    val action: String,
    val packageName: String?,
    val className: String?,
    val mimeType: String?,
    val mailtoUri: String?,
    val recipients: List<String>,
    val subject: String,
    val text: String,
    val streamUris: List<String>,
    val clipLabel: String,
    val grantReadUriPermission: Boolean,
    val hasSelector: Boolean,
    val useChooser: Boolean,
)

/**
 * Resolves installed email clients' compose activities for 0, 1, or 2+ attachments using an
 * action-aware `querySend(packageName, action, mimeType)` probe so `ACTION_SEND` and
 * `ACTION_SEND_MULTIPLE` are resolved independently (without `mailto:` selectors or `image/any`
 * clamping).
 */
object FeedbackEmailTargetResolver {
    const val ACTION_SENDTO = "android.intent.action.SENDTO"
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
    const val GMAIL_PACKAGE = "com.google.android.gm"
    const val TEXT_PLAIN_MIME = "text/plain"
    const val WILDCARD_MIME = "*/*"
    const val RFC822_MIME = "message/rfc822"
    const val CLIP_LABEL_SINGLE = "feedback_attachment"
    const val CLIP_LABEL_MULTIPLE = "feedback_attachments"

    private val RESOLVER_PACKAGES = setOf(
        "android",
        "com.android.intentresolver",
        "com.google.android.intentresolver",
        "com.android.internal.app",
        "com.android.systemui",
        "com.oplus.resolver",
        "com.coloros.resolver",
        "com.heytap.resolver",
        "com.oneplus.resolver",
        "com.miui.resolver",
        "com.huawei.android.internal.app",
    )

    private val OEM_SYSTEM_PREFIXES = listOf(
        "com.android.internal.app",
        "com.oplus.",
        "com.coloros.",
        "com.heytap.",
    )

    private val RESOLVER_ACTIVITY_MARKERS = listOf("ResolverActivity", "ChooserActivity")

    fun isSystemResolver(activity: ResolvedEmailActivity): Boolean {
        val pkg = activity.packageName.trim()
        if (pkg.isEmpty()) return true
        if (pkg in RESOLVER_PACKAGES) return true
        if (pkg.endsWith(".resolver") || pkg.endsWith(".intentresolver")) return true
        val name = activity.activityName
        if (name.startsWith("com.android.internal.app.")) return true
        return RESOLVER_ACTIVITY_MARKERS.any { name.contains(it) }
    }

    private fun isOemSystemPackage(pkg: String): Boolean =
        OEM_SYSTEM_PREFIXES.any { pkg == it.trimEnd('.') || pkg.startsWith(it) }

    fun defaultEmailPackage(
        defaultMailto: ResolvedEmailActivity?,
        mailtoActivities: List<ResolvedEmailActivity>,
    ): String? {
        val candidate = defaultMailto ?: return null
        if (isSystemResolver(candidate)) return null
        val pkg = candidate.packageName.trim()
        if (isOemSystemPackage(pkg)) {
            val isRealHandler = mailtoActivities.any { it.packageName == pkg && !isSystemResolver(it) }
            if (!isRealHandler) return null
        }
        return pkg
    }

    /**
     * Candidate email package priority:
     * 1. User's default `mailto:` app (when it is a real email client)
     * 2. Gmail (`com.google.android.gm`, dropped if no matching send activity exists)
     * 3. Remaining non-resolver `mailto:` handlers in discovery order
     */
    fun orderEmailPackages(
        defaultMailto: ResolvedEmailActivity?,
        mailtoActivities: List<ResolvedEmailActivity>,
        includeGmailIfInstalled: Boolean = true,
    ): List<String> {
        val ordered = LinkedHashSet<String>()
        defaultEmailPackage(defaultMailto, mailtoActivities)?.let { ordered += it }
        val discovered = mailtoActivities
            .filterNot { isSystemResolver(it) }
            .map { it.packageName.trim() }
            .filter { it.isNotEmpty() }
        if (GMAIL_PACKAGE in discovered || includeGmailIfInstalled) {
            ordered += GMAIL_PACKAGE
        }
        ordered += discovered
        return ordered.toList()
    }

    /**
     * `ACTION_SEND` MIME candidates for a single attachment:
     * `[primary, "<type>/any" (when subtype is concrete), wildcard, "message/rfc822"]` (distinct).
     * Never clamps `text/plain` to `image/any`.
     */
    fun sendMimeCandidates(attachmentMime: String?): List<String> {
        val primary = normalizeMime(attachmentMime)
        val typeWildcard = typeWildcardFor(primary)
        return listOfNotNull(primary, typeWildcard, WILDCARD_MIME, RFC822_MIME).distinct()
    }

    /** Computes the narrowest common MIME type across multiple attachments (wildcard when mixed). */
    fun commonMimeType(attachmentMimes: List<String>): String {
        val normalized = attachmentMimes.map { normalizeMime(it) }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return WILDCARD_MIME
        val distinct = normalized.distinct()
        if (distinct.size == 1) return distinct.first()
        val topTypes = distinct.map { it.substringBefore('/') }.distinct()
        return if (topTypes.size == 1 && topTypes.first() != "*") "${topTypes.first()}/*" else WILDCARD_MIME
    }

    /** `ACTION_SEND_MULTIPLE` MIME candidates: `[commonMime, wildcard, "message/rfc822"]` (distinct). */
    fun sendMultipleMimeCandidates(attachmentMimes: List<String>): List<String> {
        val common = commonMimeType(attachmentMimes)
        return listOf(common, WILDCARD_MIME, RFC822_MIME).distinct()
    }

    /**
     * Resolves a single package's compose activity for [action] (`ACTION_SEND` or `ACTION_SEND_MULTIPLE`).
     * Prefers an activity that also handles `mailto:` when present; otherwise returns the first
     * non-resolver concrete activity matching [action]. Returns `null` if the package has no matching
     * filter for [action].
     */
    fun findComposeActivity(
        packageName: String,
        action: String,
        mimeCandidates: List<String>,
        deliveredMime: String,
        mailtoActivities: List<ResolvedEmailActivity>,
        querySend: (packageName: String, action: String, mimeType: String) -> List<ResolvedEmailActivity>,
    ): EmailComposeTarget? {
        val mailtoNames = mailtoActivities
            .filter { it.packageName == packageName }
            .map { it.activityName }
            .toSet()
        for (mime in mimeCandidates) {
            val matches = querySend(packageName, action, mime)
                .filter { it.packageName == packageName && !isSystemResolver(it) && it.activityName.isNotBlank() }
            if (matches.isEmpty()) continue
            val best = matches.firstOrNull { it.activityName in mailtoNames } ?: matches.first()
            return EmailComposeTarget(
                packageName = packageName,
                activityName = best.activityName,
                action = action,
                mimeType = if (mime == RFC822_MIME) mime else deliveredMime,
            )
        }
        return null
    }

    fun resolveComposeTargets(
        defaultMailto: ResolvedEmailActivity?,
        mailtoActivities: List<ResolvedEmailActivity>,
        attachmentMimes: List<String>,
        querySend: (packageName: String, action: String, mimeType: String) -> List<ResolvedEmailActivity>,
    ): List<EmailComposeTarget> {
        if (attachmentMimes.isEmpty()) return emptyList()
        val action: String
        val candidates: List<String>
        val deliveredMime: String
        if (attachmentMimes.size == 1) {
            action = ACTION_SEND
            candidates = sendMimeCandidates(attachmentMimes.first())
            deliveredMime = candidates.first()
        } else {
            action = ACTION_SEND_MULTIPLE
            candidates = sendMultipleMimeCandidates(attachmentMimes)
            deliveredMime = commonMimeType(attachmentMimes)
        }
        return orderEmailPackages(defaultMailto, mailtoActivities).mapNotNull { pkg ->
            findComposeActivity(
                packageName = pkg,
                action = action,
                mimeCandidates = candidates,
                deliveredMime = deliveredMime,
                mailtoActivities = mailtoActivities,
                querySend = querySend,
            )
        }
    }

    /**
     * Plans ordered delivery attempts (explicit email targets first, chooser fallback last) for
     * 0, 1, or 2+ attachments.
     */
    fun planDelivery(
        payload: AgentFeedbackPayload,
        attachments: List<FeedbackAttachmentRef>,
        defaultMailto: ResolvedEmailActivity?,
        mailtoActivities: List<ResolvedEmailActivity>,
        querySend: (packageName: String, action: String, mimeType: String) -> List<ResolvedEmailActivity>,
    ): List<FeedbackEmailIntentSpec> {
        if (attachments.isEmpty()) {
            return listOf(
                FeedbackEmailIntentSpec(
                    action = ACTION_SENDTO,
                    packageName = null,
                    className = null,
                    mimeType = null,
                    mailtoUri = payload.mailtoUri,
                    recipients = listOf(payload.recipientEmail),
                    subject = payload.subject,
                    text = payload.body,
                    streamUris = emptyList(),
                    clipLabel = CLIP_LABEL_SINGLE,
                    grantReadUriPermission = false,
                    hasSelector = false,
                    useChooser = false,
                ),
                FeedbackEmailIntentSpec(
                    action = ACTION_SEND,
                    packageName = null,
                    className = null,
                    mimeType = RFC822_MIME,
                    mailtoUri = null,
                    recipients = listOf(payload.recipientEmail),
                    subject = payload.subject,
                    text = payload.body,
                    streamUris = emptyList(),
                    clipLabel = CLIP_LABEL_SINGLE,
                    grantReadUriPermission = false,
                    hasSelector = false,
                    useChooser = true,
                ),
            )
        }

        val mimes = attachments.map { it.mimeType }
        val uris = attachments.map { it.uri }
        val targets = resolveComposeTargets(defaultMailto, mailtoActivities, mimes, querySend)
        val isMultiple = attachments.size > 1
        val action = if (isMultiple) ACTION_SEND_MULTIPLE else ACTION_SEND
        val clipLabel = if (isMultiple) CLIP_LABEL_MULTIPLE else CLIP_LABEL_SINGLE
        val fallbackMime = if (isMultiple) commonMimeType(mimes) else sendMimeCandidates(mimes.first()).first()

        val specs = ArrayList<FeedbackEmailIntentSpec>(targets.size + 1)
        for (target in targets) {
            specs += FeedbackEmailIntentSpec(
                action = target.action,
                packageName = target.packageName,
                className = target.activityName.takeIf { it.isNotBlank() },
                mimeType = target.mimeType.ifBlank { fallbackMime },
                mailtoUri = null,
                recipients = listOf(payload.recipientEmail),
                subject = payload.subject,
                text = payload.body,
                streamUris = uris,
                clipLabel = clipLabel,
                grantReadUriPermission = true,
                hasSelector = false,
                useChooser = false,
            )
        }
        specs += FeedbackEmailIntentSpec(
            action = action,
            packageName = null,
            className = null,
            mimeType = fallbackMime,
            mailtoUri = null,
            recipients = listOf(payload.recipientEmail),
            subject = payload.subject,
            text = payload.body,
            streamUris = uris,
            clipLabel = clipLabel,
            grantReadUriPermission = true,
            hasSelector = false,
            useChooser = true,
        )
        return specs
    }

    private fun normalizeMime(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return if (cleaned.contains('/')) cleaned else WILDCARD_MIME
    }

    private fun typeWildcardFor(mime: String): String? {
        val slash = mime.indexOf('/')
        if (slash <= 0 || slash == mime.lastIndex) return null
        val type = mime.substring(0, slash)
        val sub = mime.substring(slash + 1)
        if (type == "*" || sub == "*") return null
        return "$type/*"
    }
}
