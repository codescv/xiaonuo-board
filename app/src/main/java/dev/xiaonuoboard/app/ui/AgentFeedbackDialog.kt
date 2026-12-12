package dev.xiaonuoboard.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.xiaonuoboard.app.AppContainer
import dev.xiaonuoboard.app.BuildConfig
import dev.xiaonuoboard.app.feedback.AgentFeedbackHelper
import dev.xiaonuoboard.app.feedback.AgentFeedbackLauncher
import dev.xiaonuoboard.app.feedback.FeedbackLaunchResult
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * High-contrast monochrome E-Ink Agent Feedback dialog (zero animations / shadows).
 * Supports persisted recipient email, optional title, details, optional image attachment,
 * default-ON recent (~10 min) diagnostic logs toggle, and live `xiaonuo-board: [vX.Y.Z]` subject preview.
 */
@Composable
fun AgentFeedbackDialog(
    container: AppContainer,
    initialEmail: String,
    currentVersion: String = BuildConfig.VERSION_NAME,
    onEmailSaved: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var emailInput by rememberSaveable { mutableStateOf(initialEmail) }
    var lastSavedEmail by rememberSaveable(initialEmail) {
        mutableStateOf(AgentFeedbackHelper.normalizeEmail(initialEmail))
    }
    var summaryInput by rememberSaveable { mutableStateOf("") }
    var detailsInput by rememberSaveable { mutableStateOf("") }
    var attachedImageUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var attachedImageName by rememberSaveable { mutableStateOf<String?>(null) }
    var includeLogs by rememberSaveable { mutableStateOf(true) }

    var emailError by remember { mutableStateOf<String?>(null) }
    var contentError by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            attachedImageUri = uri
            attachedImageName = AgentFeedbackHelper.sanitizeAttachmentName(
                AgentFeedbackLauncher.queryDisplayName(context, uri),
            )
            contentError = null
        }
    }

    val normalizedEmail = AgentFeedbackHelper.normalizeEmail(emailInput)
    val emailChanged = AgentFeedbackHelper.isEmailChanged(emailInput, lastSavedEmail)
    val subjectPreview = AgentFeedbackHelper.formatSubject(
        summary = summaryInput,
        versionName = currentVersion,
        detailsFallback = detailsInput,
        hasImage = attachedImageUri != null,
        strings = s,
    )

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 560.dp)
                .background(Eink.White, Eink.Shape)
                .border(3.dp, Eink.Ink, Eink.Shape)
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(s.feedbackDialogTitle, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)

            // Live subject preview (high-contrast bordered box).
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Eink.Paper, Eink.Shape)
                    .border(Eink.Border, Eink.Ink, Eink.Shape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    s.feedbackSubjectPreview(subjectPreview),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Eink.Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Persisted recipient email.
            Text(s.feedbackEmailLabel, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = emailInput,
                    onValueChange = {
                        emailInput = it
                        emailError = null
                        statusMessage = null
                    },
                    singleLine = true,
                    placeholder = { Text(AgentFeedbackHelper.EMAIL_PLACEHOLDER) },
                    isError = emailError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.weight(1f),
                )
                if (emailChanged) {
                    EinkButton(s.feedbackSaveEmailButton, enabled = !busy, fontSize = 15) {
                        val trimmed = AgentFeedbackHelper.normalizeEmail(emailInput)
                        if (trimmed.isNotEmpty() && !AgentFeedbackHelper.isValidEmail(trimmed)) {
                            emailError = s.feedbackEmailInvalid
                            statusMessage = null
                        } else {
                            emailInput = trimmed
                            lastSavedEmail = trimmed
                            emailError = null
                            onEmailSaved(trimmed)
                            statusMessage = if (trimmed.isEmpty()) s.feedbackEmailCleared else s.feedbackEmailSaved
                        }
                    }
                }
            }
            emailError?.let { Text("✗ $it", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Eink.Ink) }

            // Optional title.
            Text(s.feedbackSummaryLabel, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            OutlinedTextField(
                value = summaryInput,
                onValueChange = {
                    summaryInput = it
                    contentError = null
                },
                singleLine = true,
                placeholder = { Text(s.feedbackSummaryPlaceholder) },
                isError = contentError != null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )

            // Details.
            Text(s.feedbackDetailsLabel, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            OutlinedTextField(
                value = detailsInput,
                onValueChange = {
                    detailsInput = it
                    contentError = null
                },
                placeholder = { Text(s.feedbackDetailsPlaceholder) },
                isError = contentError != null,
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
            contentError?.let { Text("✗ $it", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Eink.Ink) }

            // Optional image picker.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EinkButton(
                    text = if (attachedImageUri == null) s.feedbackAddImage else s.feedbackChangeImage,
                    modifier = Modifier.weight(1f),
                    enabled = !busy,
                    fontSize = 15,
                ) {
                    imagePicker.launch("image/*")
                }
                if (attachedImageUri != null) {
                    EinkButton(
                        text = "✕ ${s.feedbackRemoveImage}",
                        enabled = !busy,
                        fontSize = 15,
                    ) {
                        attachedImageUri = null
                        attachedImageName = null
                    }
                }
            }
            attachedImageName?.takeIf { attachedImageUri != null }?.let { name ->
                Text(
                    text = "📎 $name",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Default-ON "Attach recent ~10 min diagnostic logs" E-Ink toggle row.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (includeLogs) Eink.Paper else Eink.White, Eink.Shape)
                    .border(Eink.Border, Eink.Ink, Eink.Shape)
                    .einkClick(enabled = !busy) { includeLogs = !includeLogs }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(s.feedbackIncludeLogsTitle, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text(s.feedbackIncludeLogsDesc, fontSize = 13.sp, color = Eink.Muted)
                }
                Box(
                    modifier = Modifier
                        .background(if (includeLogs) Eink.Ink else Eink.White, Eink.Shape)
                        .border(Eink.Border, Eink.Ink, Eink.Shape)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (includeLogs) "✓ ${s.feedbackToggleOn}" else s.feedbackToggleOff,
                        color = if (includeLogs) Eink.White else Eink.Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }

            statusMessage?.let { Text(it, fontSize = 14.sp, fontWeight = FontWeight.Bold) }

            // Action row: Cancel + Send.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                EinkButton(s.cancel, Modifier.weight(1f), enabled = !busy) { onDismiss() }
                EinkButton(
                    text = if (busy) s.feedbackSending else s.feedbackSendButton,
                    modifier = Modifier.weight(1f),
                    selected = true,
                    enabled = !busy,
                ) {
                    val validEmail = AgentFeedbackHelper.isValidEmail(normalizedEmail)
                    val hasContent = AgentFeedbackHelper.hasFeedbackContent(
                        summary = summaryInput,
                        details = detailsInput,
                        hasImage = attachedImageUri != null,
                    )
                    emailError = if (validEmail) null else s.feedbackEmailInvalid
                    contentError = if (hasContent) null else s.feedbackContentRequired
                    if (!validEmail || !hasContent) return@EinkButton

                    // Persist valid email automatically when sending.
                    if (normalizedEmail != lastSavedEmail) {
                        emailInput = normalizedEmail
                        lastSavedEmail = normalizedEmail
                        onEmailSaved(normalizedEmail)
                    }

                    busy = true
                    statusMessage = s.feedbackSending
                    val currentStrings = s
                    val settingsSnapshot = container.settings.current
                    val pickedUri = attachedImageUri
                    val pickedName = attachedImageName
                    val attachLogs = includeLogs
                    val titleCopy = summaryInput
                    val detailsCopy = detailsInput

                    scope.launch {
                        val prepared = withContext(Dispatchers.IO) {
                            AgentFeedbackLauncher.prepare(
                                context = context,
                                settings = settingsSnapshot,
                                recipientEmail = normalizedEmail,
                                summary = titleCopy,
                                details = detailsCopy,
                                imageUri = pickedUri,
                                imageDisplayName = pickedName,
                                includeLogs = attachLogs,
                                strings = currentStrings,
                            )
                        }
                        prepared.fold(
                            onSuccess = { dispatch ->
                                when (val launched = AgentFeedbackLauncher.launch(context, dispatch, currentStrings)) {
                                    FeedbackLaunchResult.Launched -> {
                                        busy = false
                                        onDismiss()
                                    }
                                    is FeedbackLaunchResult.Failed -> {
                                        busy = false
                                        statusMessage = "✗ ${launched.message}"
                                    }
                                }
                            },
                            onFailure = { err ->
                                busy = false
                                statusMessage = "✗ ${err.message ?: currentStrings.feedbackNoEmailApp}"
                            },
                        )
                    }
                }
            }
        }
    }
}
