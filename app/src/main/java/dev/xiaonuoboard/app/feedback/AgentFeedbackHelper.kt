package dev.xiaonuoboard.app.feedback

import dev.xiaonuoboard.app.BuildConfig
import dev.xiaonuoboard.app.data.DiagLogExporter
import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppStrings
import dev.xiaonuoboard.app.update.SemanticVersion
import java.util.Locale

data class FeedbackMetadata(
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    val deviceSummary: String = "",
    val booxSummary: String = "",
    val attachmentNames: List<String> = emptyList(),
)

data class AgentFeedbackRequest(
    val recipientEmail: String,
    val summary: String,
    val details: String = "",
    val versionName: String = BuildConfig.VERSION_NAME,
    val hasImage: Boolean = false,
    val includeLogs: Boolean = true,
    val metadata: FeedbackMetadata = FeedbackMetadata(versionName = versionName),
)

data class AgentFeedbackPayload(
    val recipientEmail: String,
    val subject: String,
    val body: String,
    val mailtoUri: String,
    val hasImage: Boolean,
    val includeLogs: Boolean,
)

/**
 * Pure-JVM helper for validating locally configured Agent Feedback recipient emails, enforcing the
 * content gate, formatting `xiaonuo-board: [vX.Y.Z] <summary>` subjects and `Project: xiaonuo-board`
 * metadata bodies, and building RFC 6068 `mailto:` URIs.
 *
 * Privacy invariant: zero hardcoded personal email addresses; default stored address is strictly `""`.
 */
object AgentFeedbackHelper {
    const val DEFAULT_EMAIL = ""
    const val EMAIL_PLACEHOLDER = "agent@example.com"
    const val PROJECT_ALIAS = "xiaonuo-board"
    const val DEFAULT_VERSION_TAG = "v1.1.18"
    const val MAX_SUMMARY_LENGTH = 120
    private const val FALLBACK_SUMMARY_LENGTH = 60
    private const val MAX_ATTACHMENT_NAME_LENGTH = 100
    private const val DEFAULT_ATTACHMENT_BASENAME = "feedback_image"

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val FILE_EXTENSION_REGEX = Regex("^[a-z0-9]{1,8}$")
    private val UNSAFE_FILENAME_CHARS_REGEX = Regex("[\\p{Cntrl}/\\\\:*?\"<>|]")
    private const val HEX_DIGITS = "0123456789ABCDEF"

    fun normalizeEmail(raw: String?): String = raw?.trim().orEmpty()

    fun isEmailChanged(emailInput: String, lastSavedEmail: String): Boolean =
        normalizeEmail(emailInput) != normalizeEmail(lastSavedEmail)

    /**
     * Validates a single-recipient email address without relying on Android framework stubs.
     * Rejects blanks, control characters, whitespace, invalid local/domain labels, and missing TLD.
     */
    fun isValidEmail(raw: String?): Boolean {
        val email = normalizeEmail(raw)
        if (email.isEmpty() || email.length > 254) return false
        if (email.any { it <= ' ' || it.code == 0x7F }) return false

        val atIndex = email.indexOf('@')
        if (atIndex <= 0 || email.lastIndexOf('@') != atIndex) return false

        val local = email.substring(0, atIndex)
        val domain = email.substring(atIndex + 1)
        if (local.isEmpty() || local.length > 64 || domain.isEmpty() || domain.length > 253) return false
        if (local.startsWith('.') || local.endsWith('.') || local.contains("..")) return false
        if (!local.all { it.isAsciiAlphanumeric() || it in "._%+-" }) return false

        if (domain.startsWith('.') || domain.endsWith('.') || !domain.contains('.')) return false
        val labels = domain.split('.')
        if (labels.size < 2) return false
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) return false
            if (label.startsWith('-') || label.endsWith('-')) return false
            if (!label.all { it.isAsciiAlphanumeric() || it == '-' }) return false
        }
        val tld = labels.last()
        return tld.length >= 2 && tld.all { it.isAsciiLetter() }
    }

    /**
     * Content gate: true iff at least one of title ([summary]), issue description ([details]), or
     * screenshot image ([hasImage]) is provided. Toggling diagnostic logs ON never bypasses this.
     */
    fun hasFeedbackContent(summary: String?, details: String?, hasImage: Boolean): Boolean =
        !summary.isNullOrBlank() || !details.isNullOrBlank() || hasImage

    fun canSendFeedback(
        recipientEmail: String?,
        summary: String?,
        details: String?,
        hasImage: Boolean,
    ): Boolean = isValidEmail(recipientEmail) && hasFeedbackContent(summary, details, hasImage)

    /** Normalizes `1.1.18` / `1.1.18-debug` / `v1.1.18` → `v1.1.18`. */
    fun normalizeVersionTag(versionName: String?): String {
        val stripped = versionName?.let { SemanticVersion.stripDebugSuffix(it) }.orEmpty()
        val bare = stripped.trim().removePrefix("v").removePrefix("V").trim()
        return if (bare.isEmpty()) DEFAULT_VERSION_TAG else "v$bare"
    }

    fun sanitizeSummary(
        summary: String?,
        detailsFallback: String? = null,
        hasImage: Boolean = false,
        strings: AppStrings = AppI18n.strings(),
    ): String {
        val collapsed = collapseSingleLine(summary)
        if (collapsed.isNotEmpty()) {
            return truncateWithEllipsis(collapsed, MAX_SUMMARY_LENGTH)
        }
        val firstDetailLine = detailsFallback
            ?.lineSequence()
            ?.map { collapseSingleLine(it) }
            ?.firstOrNull { it.isNotEmpty() }
            .orEmpty()
        if (firstDetailLine.isNotEmpty()) {
            return truncateWithEllipsis(firstDetailLine, FALLBACK_SUMMARY_LENGTH)
        }
        return if (hasImage) strings.feedbackImageOnlySummary else strings.feedbackDefaultSummary
    }

    /** Formats `xiaonuo-board: [v1.1.18] <summary>`. */
    fun formatSubject(
        summary: String?,
        versionName: String? = BuildConfig.VERSION_NAME,
        detailsFallback: String? = null,
        hasImage: Boolean = false,
        strings: AppStrings = AppI18n.strings(),
    ): String {
        val versionTag = normalizeVersionTag(versionName)
        val cleanSummary = sanitizeSummary(summary, detailsFallback, hasImage, strings)
        return "$PROJECT_ALIAS: [$versionTag] $cleanSummary"
    }

    /**
     * Formats the email body with user description and explicit `Project: xiaonuo-board` routing
     * metadata so email triage detects the project cleanly even when subject formatting varies.
     */
    fun formatBody(
        summary: String?,
        details: String?,
        metadata: FeedbackMetadata,
        hasImage: Boolean = false,
        strings: AppStrings = AppI18n.strings(),
    ): String {
        val normalizedDetails = details
            ?.replace("\r\n", "\n")
            ?.replace('\r', '\n')
            ?.trim()
            .orEmpty()
        val mainContent = normalizedDetails.ifEmpty { sanitizeSummary(summary, null, hasImage, strings) }
        val versionTag = normalizeVersionTag(metadata.versionName)
        return buildString {
            append(mainContent)
            append("\n\n---\n")
            append("Project: ").append(PROJECT_ALIAS).append('\n')
            append("App: XiaonuoBoard ").append(versionTag).append(" (").append(metadata.versionCode).append(")\n")
            if (metadata.deviceSummary.isNotBlank()) {
                append("Device: ").append(collapseSingleLine(metadata.deviceSummary)).append('\n')
            }
            if (metadata.booxSummary.isNotBlank()) {
                append("BOOX: ").append(collapseSingleLine(metadata.booxSummary)).append('\n')
            }
            val cleanAttachments = metadata.attachmentNames
                .map { collapseSingleLine(it) }
                .filter { it.isNotEmpty() }
            if (cleanAttachments.isNotEmpty()) {
                append("Attachments: ").append(cleanAttachments.joinToString(", ")).append('\n')
            }
        }.trimEnd()
    }

    /** RFC 3986 / RFC 6068 percent-encoding (`%20` for spaces, `%2B` for `+`). */
    fun percentEncodeUriComponent(value: String): String {
        if (value.isEmpty()) return ""
        val bytes = value.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(bytes.size + 16)
        for (b in bytes) {
            val code = b.toInt() and 0xFF
            val ch = code.toChar()
            if (isUnreservedUriChar(ch)) {
                sb.append(ch)
            } else {
                sb.append('%')
                sb.append(HEX_DIGITS[code ushr 4])
                sb.append(HEX_DIGITS[code and 0x0F])
            }
        }
        return sb.toString()
    }

    fun buildMailtoUri(
        recipientEmail: String,
        subject: String,
        body: String,
        strings: AppStrings = AppI18n.strings(),
    ): String {
        val normalizedEmail = normalizeEmail(recipientEmail)
        require(isValidEmail(normalizedEmail)) { strings.feedbackEmailInvalid }

        val atIndex = normalizedEmail.indexOf('@')
        val localPart = normalizedEmail.substring(0, atIndex)
        val domainPart = normalizedEmail.substring(atIndex + 1)
        val encodedAddr = buildString {
            for (ch in localPart) {
                if (isUnreservedUriChar(ch) || ch == '+') {
                    append(ch)
                } else {
                    append(percentEncodeUriComponent(ch.toString()))
                }
            }
            append('@')
            append(domainPart)
        }
        return "mailto:$encodedAddr?subject=${percentEncodeUriComponent(subject)}&body=${percentEncodeUriComponent(body)}"
    }

    fun buildPayload(
        request: AgentFeedbackRequest,
        strings: AppStrings = AppI18n.strings(),
    ): AgentFeedbackPayload {
        val normalizedEmail = normalizeEmail(request.recipientEmail)
        require(isValidEmail(normalizedEmail)) { strings.feedbackEmailInvalid }

        val subject = formatSubject(
            summary = request.summary,
            versionName = request.versionName,
            detailsFallback = request.details,
            hasImage = request.hasImage,
            strings = strings,
        )
        val body = formatBody(
            summary = request.summary,
            details = request.details,
            metadata = request.metadata,
            hasImage = request.hasImage,
            strings = strings,
        )
        val mailtoUri = buildMailtoUri(
            recipientEmail = normalizedEmail,
            subject = subject,
            body = body,
            strings = strings,
        )
        return AgentFeedbackPayload(
            recipientEmail = normalizedEmail,
            subject = subject,
            body = body,
            mailtoUri = mailtoUri,
            hasImage = request.hasImage,
            includeLogs = request.includeLogs,
        )
    }

    /** Produces a safe single-segment filename for staged feedback attachments. */
    fun sanitizeAttachmentName(
        rawName: String?,
        extension: String? = null,
    ): String {
        val baseName = rawName.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(UNSAFE_FILENAME_CHARS_REGEX, "_")
            .trim()
            .trim('.')
            .ifEmpty { DEFAULT_ATTACHMENT_BASENAME }
        val cleanExt = extension?.trim()
            ?.trimStart('.')
            ?.lowercase(Locale.ROOT)
            ?.takeIf { FILE_EXTENSION_REGEX.matches(it) }
        val withExt = if (cleanExt != null && !baseName.contains('.')) "$baseName.$cleanExt" else baseName
        if (withExt.length <= MAX_ATTACHMENT_NAME_LENGTH) return withExt
        val dot = withExt.lastIndexOf('.')
        val suffix = if (dot > 0 && withExt.length - dot <= 9) withExt.substring(dot) else ""
        return withExt.take((MAX_ATTACHMENT_NAME_LENGTH - suffix.length).coerceAtLeast(1)) + suffix
    }

    fun deviceSummary(info: DiagLogExporter.DeviceInfo = DiagLogExporter.DeviceInfo.current()): String {
        val hw = listOf(info.manufacturer, info.model).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        val os = if (info.androidRelease.isNotBlank()) "Android ${info.androidRelease} (API ${info.sdkInt})" else "API ${info.sdkInt}"
        return listOf(hw, os).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun collapseSingleLine(text: String?): String {
        if (text.isNullOrBlank()) return ""
        return text.replace(WHITESPACE_REGEX, " ").trim()
    }

    private fun truncateWithEllipsis(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        return text.take((maxChars - 1).coerceAtLeast(1)).trimEnd() + "\u2026"
    }

    private fun Char.isAsciiLetter(): Boolean = (this in 'a'..'z') || (this in 'A'..'Z')

    private fun Char.isAsciiAlphanumeric(): Boolean = isAsciiLetter() || (this in '0'..'9')

    private fun isUnreservedUriChar(ch: Char): Boolean =
        ch.isAsciiAlphanumeric() || ch == '-' || ch == '_' || ch == '.' || ch == '~'
}
