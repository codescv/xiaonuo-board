package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.data.DiagnosticLogRedactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class DiagnosticLogRedactorTest {

    @Test
    fun redactsWifiQrCredentials() {
        val raw = "qr=WIFI:T:WPA;S:HomeNet;P:SuperSecret123;;"
        val out = DiagnosticLogRedactor.redact(raw)
        assertEquals("qr=WIFI:T:WPA;S:HomeNet;P:<redacted>;;", out)
        assertEquals(out, DiagnosticLogRedactor.redact(out))

        val escaped = """WIFI:S:My\;Net;P:sec\;ret;;"""
        val outEsc = DiagnosticLogRedactor.redact(escaped)
        assertEquals("""WIFI:S:My\;Net;P:<redacted>;;""", outEsc)
        assertEquals(outEsc, DiagnosticLogRedactor.redact(outEsc))
    }

    @Test
    fun redactsAuthorizationHeadersAndStandaloneSchemes() {
        val cases = listOf(
            "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig" to "Authorization: Bearer <redacted>",
            "Authorization: Basic dXNlcjpwYXNz" to "Authorization: Basic <redacted>",
            "Authorization: Bearer short" to "Authorization: Bearer <redacted>",
            "hdr Bearer abcdefgh12345678 ok" to "hdr Bearer <redacted> ok",
            "hdr Basic dXNlcjpwYXNz ok" to "hdr Basic <redacted> ok",
            "Bearer of good news" to "Bearer of good news",
        )
        for ((input, expected) in cases) {
            val actual = DiagnosticLogRedactor.redact(input)
            assertEquals("input=$input", expected, actual)
            assertEquals("idempotent for $input", actual, DiagnosticLogRedactor.redact(actual))
        }
    }

    @Test
    fun redactsUrlEmbeddedCredentialsWithoutBreakingPortsOrQueryEmails() {
        val cases = listOf(
            "https://alice:s3cr3t@dav.example.org/files" to "https://alice:<redacted>@dav.example.org/files",
            "webdavs://bob:p%40ss@dav.example.org:443/sync" to "webdavs://bob:<redacted>@dav.example.org:443/sync",
            "ftps://ftpuser:ftppass@example.com/pub" to "ftps://ftpuser:<redacted>@example.com/pub",
            "wss://relay:tokpass@relay.example.net/ws" to "wss://relay:<redacted>@relay.example.net/ws",
            "https://example.com:8080/path?email=agent@example.com" to "https://example.com:8080/path?email=agent@example.com",
            "https://example.com:8080?email=agent@example.com" to "https://example.com:8080?email=agent@example.com",
        )
        for ((input, expected) in cases) {
            val actual = DiagnosticLogRedactor.redact(input)
            assertEquals("input=$input", expected, actual)
            assertEquals("idempotent for $input", actual, DiagnosticLogRedactor.redact(actual))
        }
    }

    @Test
    fun redactsJsonKvHeaderQueryAndGoogleApiKeySecrets() {
        val raw = listOf(
            """{"password":"p1_val","ftp_password":"p2_val","webdav_password":"p3_val","client_secret":"cs_val","access_token":"at_val","refresh_token":"rt_val","id_token":"it_val","api_key":"ak_val","apikey":"ak2_val","x_api_key":"xak_val","x-goog-api-key":"AIzaSyD123456789012345678901","pin":"9876"}""",
            "ftp_password=fp1 webdav_password=wp1 x-goog-api-key: AIzaSyTestKey123456789012345 x-api-key=secret99 pin=4321",
            "https://api.example.com/v1?key=qkey123&api_key=qak&access_token=qat&code=oauth99&model=gemini",
            "leaked standalone AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz",
        ).joinToString("\n")

        val redacted = DiagnosticLogRedactor.redact(raw)
        for (secret in listOf(
            "p1_val", "p2_val", "p3_val", "cs_val", "at_val", "rt_val", "it_val", "ak_val", "ak2_val", "xak_val", "9876",
            "fp1", "wp1", "secret99", "4321", "qkey123", "qak", "qat", "oauth99",
            "AIzaSyD123456789012345678901", "AIzaSyTestKey123456789012345", "AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz",
        )) {
            assertFalse("secret '$secret' leaked in:\n$redacted", redacted.contains(secret))
        }
        assertTrue("non-secret query param preserved", redacted.contains("model=gemini"))
        assertEquals("idempotent", redacted, DiagnosticLogRedactor.redact(redacted))
    }

    @Test
    fun redactsSessionTokensToFourCharPrefixOrEllipsis() {
        val cases = listOf(
            """{"tok":"abcdef123","token":"1234"}""" to """{"tok":"abcd…","token":"…"}""",
            "tok=abcdef123 token=xy access_token=fullsecret" to "tok=abcd… token=… access_token=<redacted>",
            "tok=abcd… token=…" to "tok=abcd… token=…",
            """token="abcdef123" tok='1234'""" to """token="abcd…" tok='…'""",
        )
        for ((input, expected) in cases) {
            val actual = DiagnosticLogRedactor.redact(input)
            assertEquals("input=$input", expected, actual)
            assertEquals("idempotent for $input", actual, DiagnosticLogRedactor.redact(actual))
        }
    }

    @Test
    fun redactsQuotedKvSecretsAndHandlesEscapedNewlinesAndLongValuesWithoutStackOverflow() {
        // Gate 2 B2: double- and single-quoted KV secret values.
        val quoted = """password="hunter2q" api_key='akq123' secret: 'scq456' x-api-key="xak789""""
        val redactedQuoted = DiagnosticLogRedactor.redact(quoted)
        assertEquals(
            """password="<redacted>" api_key='<redacted>' secret: '<redacted>' x-api-key="<redacted>"""",
            redactedQuoted,
        )
        assertEquals("idempotent quoted KV", redactedQuoted, DiagnosticLogRedactor.redact(redactedQuoted))

        // Already-escaped \n single-line input defense-in-depth.
        val escaped = """err\nhttps://u:pw123@dav.example.org\nAuthorization: Bearer abcdef123456\npassword="quotedPw"\ntoken='toksecret99'"""
        val redactedEsc = DiagnosticLogRedactor.redact(escaped)
        assertFalse(redactedEsc.contains("pw123"))
        assertFalse(redactedEsc.contains("abcdef123456"))
        assertFalse(redactedEsc.contains("quotedPw"))
        assertFalse(redactedEsc.contains("toksecret99"))
        assertEquals("idempotent escaped newline", redactedEsc, DiagnosticLogRedactor.redact(redactedEsc))

        // Gate 2 N1: 6k+ char values must not trigger StackOverflowError on desktop JVM.
        val longSecret = "S".repeat(6_000)
        val longWifi = "WIFI:T:WPA;S:Net;P:$longSecret;;"
        val longJson = """{"password":"$longSecret","tok":"$longSecret"}"""
        val longKv = "password=$longSecret secret='$longSecret'"

        assertEquals("WIFI:T:WPA;S:Net;P:<redacted>;;", DiagnosticLogRedactor.redact(longWifi))
        assertEquals("""{"password":"<redacted>","tok":"SSSS…"}""", DiagnosticLogRedactor.redact(longJson))
        assertEquals("password=<redacted> secret='<redacted>'", DiagnosticLogRedactor.redact(longKv))
    }

    @Test
    fun formatLineUsesNumericOffsetRedactsBeforeTruncatingAndPreservesSurrogates() {
        val tsLine = DiagnosticLogRedactor.formatLine(
            wallTimeMs = 1_700_000_000_123L,
            tag = "ai/client!",
            message = "line1\r\npassword=line2secret\nBearer eyJhbGciOiJIUzI1NiJ9\nAIzaSy0123456789012345678901",
            zone = ZoneOffset.UTC,
        )
        // Must use numeric offset +00:00, never 'Z'.
        assertTrue("expected +00:00 offset: $tsLine", tsLine.startsWith("2023-11-14T22:13:20.123+00:00 [AICLIENT] "))
        assertFalse("must not contain Z offset", tsLine.substring(0, 30).contains('Z'))
        assertTrue(
            "newlines collapsed and multiline secrets redacted: $tsLine",
            tsLine.contains("""line1\npassword=<redacted>\nBearer <redacted>\n<redacted>"""),
        )
        assertFalse("secret removed", tsLine.contains("AIzaSy0123456789012345678901"))
        assertFalse("multiline password removed", tsLine.contains("line2secret"))
        assertFalse("multiline bearer removed", tsLine.contains("eyJhbGciOiJIUzI1NiJ9"))

        // Redaction runs BEFORE truncation so a secret straddling the 4000-char boundary is never bisected.
        val padding = "a".repeat(3990)
        val secret = "AIzaSyBoundarySecret012345678901"
        val formatted = DiagnosticLogRedactor.sanitizeAndRedactMessage("$padding $secret", maxChars = 4000)
        assertFalse("secret must not leak even partially", formatted.contains("AIzaSy"))
        assertTrue("maxChars enforced", formatted.length <= 4000)

        // Surrogate-pair boundary safety: emoji takes 2 UTF-16 code units.
        val emoji = "\uD83D\uDE00"
        val withEmoji = "abc$emoji"
        val cut = DiagnosticLogRedactor.truncateCharsSafe(withEmoji, maxChars = 4)
        assertEquals("abc", cut)
        assertFalse("must not leave unpaired high surrogate", cut.isNotEmpty() && cut.last().isHighSurrogate())
    }
}
