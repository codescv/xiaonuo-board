package dev.xiaonuoboard.app.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Scrubs secrets from diagnostic logs at export and crash time (never called on stylus hot paths).
 * Pure JVM; implements the unified cross-platform redaction rules.
 *
 * Invariant: strictly idempotent — `redact(redact(x)) == redact(x)`.
 */
object DiagnosticLogRedactor {
    const val REDACTED = "<redacted>"
    const val ELLIPSIS = "\u2026"
    const val TOKEN_PREFIX_CHARS = 4
    const val MAX_MESSAGE_CHARS = 4000

    private const val REDACTED_LITERAL = "<redacted>"

    private val ISO_OFFSET_MILLIS: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx", Locale.US)

    /** Secret key names whose values are fully removed (supports optional `foo_` / `foo-` prefixes). */
    private const val SECRET_KEY =
        "(?:[A-Za-z0-9]+[_-])*(?:pass|password|passwd|pwd|passphrase|psk|secret|client_secret|" +
            "access_token|refresh_token|id_token|api[_-]?key|apikey|x[_-]api[_-]key|x[_-]goog[_-]api[_-]key|pin)"

    /** Unquoted value: stops at whitespace, delimiters, or an escaped newline (`\n`). */
    private const val VALUE = """(?:(?!\\n)[^\s&;,"'()}\]])+"""

    /** Session / announce token keys truncated to a 4-char prefix + `…`. */
    private const val TOKEN_KEY = "(?:tok|token)"

    private val wifiPassword = Regex(
        """(WIFI:(?:[A-Za-z]{1,8}:(?:\\.|[^;\\])*;)*?P:)(?:\\.|[^;\\])*""",
        RegexOption.IGNORE_CASE,
    )

    private val urlCredentials = Regex(
        """((?:https?|ftps?|webdavs?|wss?)://[^/\s:@?#]+:)(?!$REDACTED_LITERAL@)[^/\s@?#]+(@)""",
        RegexOption.IGNORE_CASE,
    )

    private val authHeader = Regex(
        """(Authorization\s*:\s*(?:Bearer|Basic)\s+)(?!$REDACTED_LITERAL)$VALUE""",
        RegexOption.IGNORE_CASE,
    )

    private val authScheme = Regex(
        """(?:(?<=\\n)|\b)(Bearer|Basic)\s+(?!$REDACTED_LITERAL)[A-Za-z0-9._~+/=-]{8,}""",
        RegexOption.IGNORE_CASE,
    )

    private val jsonSecret = Regex(
        """("$SECRET_KEY"\s*:\s*)"(?:\\.|[^"\\])*"""",
        RegexOption.IGNORE_CASE,
    )

    private val querySecret = Regex(
        """(?<=[?&])(key|api_key|apikey|access_token|refresh_token|id_token|client_secret|password|passwd|pwd|secret|code)(=)(?!$REDACTED_LITERAL)[^&\s#;"'()}\]]+""",
        RegexOption.IGNORE_CASE,
    )

    private val kvSecret = Regex(
        """(?:(?<=\\n)|(?<![A-Za-z0-9_-]))($SECRET_KEY)(\s*[=:]\s*)(?!$REDACTED_LITERAL)$VALUE""",
        RegexOption.IGNORE_CASE,
    )

    private val googleApiKey = Regex("""AIza[0-9A-Za-z_-]{20,}""")

    private val jsonToken = Regex(
        """("$TOKEN_KEY"\s*:\s*)"((?:\\.|[^"\\])*)"""",
        RegexOption.IGNORE_CASE,
    )

    private val kvToken = Regex(
        """(?:(?<=\\n)|(?<![A-Za-z0-9_-]))($TOKEN_KEY)(\s*=\s*)($VALUE)""",
        RegexOption.IGNORE_CASE,
    )

    private val TAG_INVALID = Regex("[^A-Z0-9_-]")

    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var s = input
        s = wifiPassword.replace(s) { m -> m.groupValues[1] + REDACTED }
        s = urlCredentials.replace(s) { m -> m.groupValues[1] + REDACTED + m.groupValues[2] }
        s = authHeader.replace(s) { m -> m.groupValues[1] + REDACTED }
        s = jsonSecret.replace(s) { m -> m.groupValues[1] + "\"" + REDACTED + "\"" }
        s = querySecret.replace(s) { m -> m.groupValues[1] + m.groupValues[2] + REDACTED }
        s = kvSecret.replace(s) { m -> m.groupValues[1] + m.groupValues[2] + REDACTED }
        s = authScheme.replace(s) { m -> m.groupValues[1] + " " + REDACTED }
        s = googleApiKey.replace(s, REDACTED)
        s = jsonToken.replace(s) { m -> m.groupValues[1] + "\"" + tokenPrefix(m.groupValues[2]) + "\"" }
        s = kvToken.replace(s) { m -> m.groupValues[1] + m.groupValues[2] + tokenPrefix(m.groupValues[3]) }
        return s
    }

    /**
     * `abcdef123` → `abcd…`; values of ≤4 chars collapse to `…` (a 4-char prefix would expose the
     * entire token); empty stays empty. Already-truncated values (`abcd…` / `…`) are unchanged.
     */
    fun tokenPrefix(token: String?): String {
        if (token.isNullOrEmpty()) return ""
        if (token == REDACTED) return token
        if (token.endsWith(ELLIPSIS) && token.length <= TOKEN_PREFIX_CHARS + ELLIPSIS.length) return token
        if (token.length <= TOKEN_PREFIX_CHARS) return ELLIPSIS
        return token.take(TOKEN_PREFIX_CHARS) + ELLIPSIS
    }

    fun sanitizeTag(raw: String?): String {
        val cleaned = raw.orEmpty().trim().uppercase(Locale.ROOT).replace(TAG_INVALID, "")
        return cleaned.ifEmpty { "APP" }
    }

    /**
     * Formats an ISO-8601 local timestamp with an explicit numeric UTC offset (never `Z`):
     * `YYYY-MM-DDTHH:mm:ss.SSS±HH:MM`.
     */
    fun formatIsoTimestamp(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMs).atZone(zone).format(ISO_OFFSET_MILLIS)

    /**
     * Collapses line breaks to `\n`, redacts secrets BEFORE truncating at [maxChars] (UTF-16
     * surrogate-boundary safe) so truncation never bisects a secret token.
     */
    fun sanitizeAndRedactMessage(message: String, maxChars: Int = MAX_MESSAGE_CHARS): String {
        val singleLine = message
            .replace("\r\n", "\\n")
            .replace("\r", "\\n")
            .replace("\n", "\\n")
        val redacted = redact(singleLine)
        return truncateCharsSafe(redacted, maxChars)
    }

    /** Unified cross-platform line format: `YYYY-MM-DDTHH:mm:ss.SSS±HH:MM [TAG] <redacted message>`. */
    fun formatLine(
        wallTimeMs: Long,
        tag: String,
        message: String,
        zone: ZoneId = ZoneId.systemDefault(),
        maxChars: Int = MAX_MESSAGE_CHARS,
    ): String {
        val ts = formatIsoTimestamp(wallTimeMs, zone)
        val cleanTag = sanitizeTag(tag)
        val cleanMsg = sanitizeAndRedactMessage(message, maxChars)
        return "$ts [$cleanTag] $cleanMsg"
    }

    internal fun truncateCharsSafe(s: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (s.length <= maxChars) return s
        var end = maxChars
        if (end > 0 && s[end - 1].isHighSurrogate()) {
            end--
        }
        return s.substring(0, end)
    }
}
