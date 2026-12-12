package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.feedback.AgentFeedbackHelper
import dev.xiaonuoboard.app.feedback.AgentFeedbackLauncher
import dev.xiaonuoboard.app.feedback.AgentFeedbackRequest
import dev.xiaonuoboard.app.feedback.FeedbackAttachmentRef
import dev.xiaonuoboard.app.feedback.FeedbackEmailTargetResolver
import dev.xiaonuoboard.app.feedback.FeedbackMetadata
import dev.xiaonuoboard.app.feedback.ResolvedEmailActivity
import dev.xiaonuoboard.app.i18n.EnStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AgentFeedbackAndResolverTest {

    private val gmail = FeedbackEmailTargetResolver.GMAIL_PACKAGE
    private val k9 = "com.fsck.k9"
    private val outlook = "com.microsoft.office.outlook"

    @Test
    fun feedbackHelperDefaultsValidationContentGateAndSubjectBodyFormatting() {
        assertEquals("", AgentFeedbackHelper.DEFAULT_EMAIL)
        assertEquals("agent@example.com", AgentFeedbackHelper.EMAIL_PLACEHOLDER)
        assertEquals("xiaonuo-board", AgentFeedbackHelper.PROJECT_ALIAS)
        assertEquals("v1.1.18", AgentFeedbackHelper.DEFAULT_VERSION_TAG)

        // Email validation.
        assertTrue(AgentFeedbackHelper.isValidEmail("agent@example.com"))
        assertTrue(AgentFeedbackHelper.isValidEmail("  user+vibe@sub.example.org "))
        assertFalse(AgentFeedbackHelper.isValidEmail(""))
        assertFalse(AgentFeedbackHelper.isValidEmail("not-an-email"))
        assertFalse(AgentFeedbackHelper.isValidEmail("a@b"))
        assertFalse(AgentFeedbackHelper.isValidEmail("a..b@example.com"))
        assertFalse(AgentFeedbackHelper.isValidEmail("bad\nemail@example.com"))

        // Content gate: toggling logs ON does NOT bypass requiring title, details, or image.
        assertFalse(AgentFeedbackHelper.hasFeedbackContent("", "", hasImage = false))
        assertFalse(AgentFeedbackHelper.canSendFeedback("agent@example.com", "  ", "\n", hasImage = false))
        assertTrue(AgentFeedbackHelper.canSendFeedback("agent@example.com", "Title", "", hasImage = false))
        assertTrue(AgentFeedbackHelper.canSendFeedback("agent@example.com", "", "Details", hasImage = false))
        assertTrue(AgentFeedbackHelper.canSendFeedback("agent@example.com", "", "", hasImage = true))

        // Subject strips -debug and formats xiaonuo-board: [v1.1.18] <summary>.
        assertEquals(
            "xiaonuo-board: [v1.1.18] Pen lag on Regal",
            AgentFeedbackHelper.formatSubject("Pen lag\non Regal", "1.1.18-debug", strings = EnStrings),
        )
        assertEquals(
            "xiaonuo-board: [v1.1.18] First detail line",
            AgentFeedbackHelper.formatSubject("", "1.1.18", detailsFallback = "\n  First detail line \nsecond", strings = EnStrings),
        )
        assertEquals(
            "xiaonuo-board: [v1.1.18] Screenshot feedback",
            AgentFeedbackHelper.formatSubject("", "1.1.18", hasImage = true, strings = EnStrings),
        )

        // Payload carries Project: xiaonuo-board and RFC 6068 %20 encoding (never '+').
        val payload = AgentFeedbackHelper.buildPayload(
            AgentFeedbackRequest(
                recipientEmail = "agent+vibe@example.com",
                summary = "Fill glitch",
                details = "Tapping corner left white pixel",
                versionName = "1.1.18-debug",
                hasImage = true,
                includeLogs = true,
                metadata = FeedbackMetadata(
                    versionName = "1.1.18-debug",
                    versionCode = 21,
                    deviceSummary = "ONYX Tab Ultra C · Android 11 (API 30)",
                    booxSummary = "EPD+TouchHelper",
                    attachmentNames = listOf("shot.png", "xiaonuo-board-android-diag-20261212-000000.txt"),
                ),
            ),
            strings = EnStrings,
        )
        assertEquals("xiaonuo-board: [v1.1.18] Fill glitch", payload.subject)
        assertTrue(payload.body.contains("Project: xiaonuo-board"))
        assertTrue(payload.body.contains("App: XiaonuoBoard v1.1.18 (21)"))
        assertTrue(payload.body.contains("Attachments: shot.png, xiaonuo-board-android-diag-20261212-000000.txt"))
        assertTrue(payload.mailtoUri.startsWith("mailto:agent+vibe@example.com?subject="))
        assertTrue(payload.mailtoUri.contains("%20"))
        assertFalse(payload.mailtoUri.substringAfter("?").contains("+"))
    }

    @Test
    fun resolverZeroAttachmentsUsesActionSendToWithChooserFallback() {
        val payload = samplePayload()
        val specs = FeedbackEmailTargetResolver.planDelivery(
            payload = payload,
            attachments = emptyList(),
            defaultMailto = ResolvedEmailActivity(gmail, "com.google.android.gm.ComposeActivityGmailExternal"),
            mailtoActivities = emptyList(),
            querySend = { _, _, _ -> emptyList() },
        )
        assertEquals(2, specs.size)
        assertEquals(FeedbackEmailTargetResolver.ACTION_SENDTO, specs[0].action)
        assertEquals(payload.mailtoUri, specs[0].mailtoUri)
        assertFalse(specs[0].hasSelector)
        assertFalse(specs[0].useChooser)

        assertEquals(FeedbackEmailTargetResolver.ACTION_SEND, specs[1].action)
        assertEquals(FeedbackEmailTargetResolver.RFC822_MIME, specs[1].mimeType)
        assertTrue(specs[1].useChooser)
        assertFalse(specs[1].hasSelector)
    }

    @Test
    fun resolverSingleTextLogDoesNotClampToImageMime() {
        val probed = mutableListOf<Triple<String, String, String>>()
        val mimes = FeedbackEmailTargetResolver.sendMimeCandidates("text/plain")
        assertEquals(listOf("text/plain", "text/*", "*/*", "message/rfc822"), mimes)
        assertFalse("must never probe image/* for text/plain", "image/*" in mimes)

        val gmailCompose = ResolvedEmailActivity(gmail, "com.google.android.gm.ComposeActivityGmailExternal")
        val specs = FeedbackEmailTargetResolver.planDelivery(
            payload = samplePayload(),
            attachments = listOf(FeedbackAttachmentRef("content://app/feedback/log.txt", "text/plain")),
            defaultMailto = gmailCompose,
            mailtoActivities = listOf(gmailCompose),
        ) { pkg, action, mime ->
            probed += Triple(pkg, action, mime)
            if (pkg == gmail && action == FeedbackEmailTargetResolver.ACTION_SEND && mime == "text/plain") {
                listOf(gmailCompose)
            } else {
                emptyList()
            }
        }

        assertTrue(probed.all { it.second == FeedbackEmailTargetResolver.ACTION_SEND })
        assertFalse(probed.any { it.third == "image/*" })
        assertEquals(2, specs.size)
        val primary = specs[0]
        assertEquals(FeedbackEmailTargetResolver.ACTION_SEND, primary.action)
        assertEquals(gmail, primary.packageName)
        assertEquals(gmailCompose.activityName, primary.className)
        assertEquals("text/plain", primary.mimeType)
        assertEquals(listOf("content://app/feedback/log.txt"), primary.streamUris)
        assertTrue(primary.grantReadUriPermission)
        assertFalse(primary.hasSelector)
        assertFalse(primary.useChooser)
    }

    @Test
    fun resolverMultipleAttachmentsUsesActionSendMultipleDistinctActivityAndFallback() {
        assertEquals(
            listOf("*/*", "message/rfc822"),
            FeedbackEmailTargetResolver.sendMultipleMimeCandidates(listOf("image/png", "text/plain")),
        )
        assertEquals(
            listOf("image/*", "*/*", "message/rfc822"),
            FeedbackEmailTargetResolver.sendMultipleMimeCandidates(listOf("image/png", "image/jpeg")),
        )

        val k9Mailto = ResolvedEmailActivity(k9, "com.fsck.k9.activity.MessageCompose")
        val gmailMailto = ResolvedEmailActivity(gmail, "com.google.android.gm.ComposeActivityGmailExternal")
        val gmailMulti = ResolvedEmailActivity(gmail, "com.google.android.gm.ComposeActivityGmailMulti")
        val resolverNoise = ResolvedEmailActivity("com.oplus.resolver", "com.oplus.resolver.OplusResolverActivity")

        val attachments = listOf(
            FeedbackAttachmentRef("content://app/feedback/shot.png", "image/png"),
            FeedbackAttachmentRef("content://app/feedback/log.txt", "text/plain"),
        )

        // Scenario A: Default app (k9) supports ACTION_SEND only, NOT ACTION_SEND_MULTIPLE.
        // Gmail exposes a DIFFERENT activity class for ACTION_SEND_MULTIPLE than mailto:.
        val specsA = FeedbackEmailTargetResolver.planDelivery(
            payload = samplePayload(),
            attachments = attachments,
            defaultMailto = k9Mailto,
            mailtoActivities = listOf(resolverNoise, k9Mailto, gmailMailto),
        ) { pkg, action, mime ->
            when {
                pkg == k9 && action == FeedbackEmailTargetResolver.ACTION_SEND -> listOf(k9Mailto)
                pkg == k9 && action == FeedbackEmailTargetResolver.ACTION_SEND_MULTIPLE -> emptyList()
                pkg == gmail && action == FeedbackEmailTargetResolver.ACTION_SEND_MULTIPLE && mime == "*/*" ->
                    listOf(resolverNoise, gmailMulti)
                else -> emptyList()
            }
        }

        // k9 skipped -> Gmail's distinct ACTION_SEND_MULTIPLE activity selected -> chooser fallback last.
        assertEquals(2, specsA.size)
        val first = specsA[0]
        assertEquals(FeedbackEmailTargetResolver.ACTION_SEND_MULTIPLE, first.action)
        assertEquals(gmail, first.packageName)
        assertEquals(gmailMulti.activityName, first.className)
        assertEquals("*/*", first.mimeType)
        assertEquals(listOf("content://app/feedback/shot.png", "content://app/feedback/log.txt"), first.streamUris)
        assertEquals(FeedbackEmailTargetResolver.CLIP_LABEL_MULTIPLE, first.clipLabel)
        assertTrue(first.grantReadUriPermission)
        assertFalse(first.hasSelector)
        assertFalse(first.useChooser)

        val chooser = specsA[1]
        assertEquals(FeedbackEmailTargetResolver.ACTION_SEND_MULTIPLE, chooser.action)
        assertEquals("*/*", chooser.mimeType)
        assertTrue(chooser.useChooser)
        assertFalse(chooser.hasSelector)

        // Scenario B: NO email package supports ACTION_SEND_MULTIPLE -> only chooser fallback returned.
        val specsB = FeedbackEmailTargetResolver.planDelivery(
            payload = samplePayload(),
            attachments = attachments,
            defaultMailto = ResolvedEmailActivity(outlook, "com.microsoft.office.outlook.Compose"),
            mailtoActivities = listOf(ResolvedEmailActivity(outlook, "com.microsoft.office.outlook.Compose")),
        ) { _, _, _ -> emptyList() }
        assertEquals(1, specsB.size)
        assertTrue(specsB[0].useChooser)
        assertEquals(FeedbackEmailTargetResolver.ACTION_SEND_MULTIPLE, specsB[0].action)
        assertEquals("*/*", specsB[0].mimeType)
    }

    @Test
    fun purgeStaleFeedbackFilesPreservesFreshSiblingsAndDeletesOver24h() {
        val dir = Files.createTempDirectory("xiaonuo-fb-cache-test").toFile()
        try {
            val now = 1_700_100_000_000L
            val freshImage = File(dir, "1_shot.png").apply { writeBytes(byteArrayOf(1, 2, 3)); setLastModified(now - 1_000L) }
            val freshLog = File(dir, "xiaonuo-board-android-diag.txt").apply { writeText("log"); setLastModified(now - 500L) }
            val staleFile = File(dir, "old.txt").apply { writeText("old"); setLastModified(now - 25L * 60L * 60_000L) }

            AgentFeedbackLauncher.purgeStaleFeedbackFiles(dir, nowMs = now)

            assertTrue("fresh screenshot preserved", freshImage.exists())
            assertTrue("fresh log preserved", freshLog.exists())
            assertFalse("stale >24h file purged", staleFile.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun manifestDeclaresFullQueriesAndFilePathsExposesFeedbackCache() {
        val mainDir = listOf("src/main", "app/src/main").map(::File).first { File(it, "AndroidManifest.xml").isFile }
        val manifest = File(mainDir, "AndroidManifest.xml").readText()
        val filePaths = File(mainDir, "res/xml/file_paths.xml").readText()

        for (required in listOf(
            "<queries>",
            "android.intent.action.SENDTO",
            "android.intent.action.VIEW",
            "android.intent.action.SEND",
            "android.intent.action.SEND_MULTIPLE",
            """android:scheme="mailto"""",
            """android:mimeType="image/*"""",
            """android:mimeType="text/plain"""",
            """android:mimeType="*/*"""",
            """android:mimeType="message/rfc822"""",
            """android:name="com.google.android.gm"""",
        )) {
            assertTrue("AndroidManifest.xml missing $required", manifest.contains(required))
        }

        assertTrue(
            "file_paths.xml missing feedback cache-path",
            filePaths.contains("""<cache-path name="feedback" path="feedback/" />"""),
        )
    }

    private fun samplePayload() = AgentFeedbackHelper.buildPayload(
        AgentFeedbackRequest(
            recipientEmail = "agent@example.com",
            summary = "Sample issue",
            details = "Steps to reproduce",
            versionName = "1.1.18",
            hasImage = true,
            includeLogs = true,
            metadata = FeedbackMetadata(versionName = "1.1.18", versionCode = 21),
        ),
        strings = EnStrings,
    )
}
