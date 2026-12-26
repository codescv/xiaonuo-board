package dev.xiaonuoboard.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.xiaonuoboard.app.AppContainer
import dev.xiaonuoboard.app.ai.AiPipeline
import dev.xiaonuoboard.app.ai.GeminiException
import dev.xiaonuoboard.app.ai.GeminiModels
import dev.xiaonuoboard.app.ai.InlineImage
import dev.xiaonuoboard.app.ai.InterpretedPrompt
import dev.xiaonuoboard.app.ai.PromptBuilder
import dev.xiaonuoboard.app.ai.PromptInterpreter
import dev.xiaonuoboard.app.ai.VoiceRecorder
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** What the user has entered on the generate screen; it outlives a trip to the character manager. */
@Stable
class GenerateDraft {
    var text by mutableStateOf("")
    var selected by mutableStateOf(listOf<String>())

    fun reset() {
        text = ""
        selected = emptyList()
    }
}

private enum class GenPhase { IDLE, RECORDING, RECOGNIZING, GENERATING, SAVING }

private class GenResult(val output: AiPipeline.Output, val prompt: InterpretedPrompt, val usedFallback: Boolean)

/** An understanding result and the exact (text, characters) it was made for. */
private class Understood(val text: String, val characterIds: List<String>, val prompt: InterpretedPrompt)

/**
 * Make a new AI picture: pick reference characters, say or type what to draw, then generate the
 * line art + colored reference. Spoken requests are shown (text + matched characters) before
 * anything is generated.
 */
@Composable
fun GenerateScreen(
    container: AppContainer,
    draft: GenerateDraft,
    onBack: () -> Unit,
    onManageCharacters: () -> Unit,
    onColorNow: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val characters by container.characters.characters.collectAsState()
    val settings by container.settings.settings.collectAsState()
    var phase by remember { mutableStateOf(GenPhase.IDLE) }
    var status by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<GenResult?>(null) }
    var understood by remember { mutableStateOf<Understood?>(null) }
    val ioJobs = remember { JobTracker() }
    val disposed = remember { AtomicBoolean(false) }
    val recorder = remember { VoiceRecorder() }
    val locked = phase != GenPhase.IDLE

    // Listening, recognising, drawing and saving take a while: keep the screen from sleeping meanwhile.
    val hostView = LocalView.current
    DisposableEffect(locked) {
        hostView.keepScreenOn = locked
        onDispose { hostView.keepScreenOn = false }
    }

    // Free the preview bitmaps when a result is replaced or the screen leaves, after every job that reads them.
    DisposableEffect(result) {
        val r = result
        onDispose {
            if (r != null) container.appScope.launch {
                ioJobs.joinAll()
                r.output.line.recycle()
                r.output.ref?.recycle()
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            disposed.set(true)
            recorder.stop()
        }
    }

    fun startRecording() {
        if (recorder.start()) {
            phase = GenPhase.RECORDING
            status = s.voiceListening
        } else {
            status = s.voiceMicFailed
        }
    }

    fun finishRecording() {
        if (phase != GenPhase.RECORDING) return
        val clip = recorder.stop()
        if (clip == null || !clip.isUsable) {
            phase = GenPhase.IDLE
            status = s.voiceTooQuiet
            return
        }
        val currentStrings = s
        val library = characters
        val preselected = draft.selected.filter { id -> library.any { it.id == id } }
        val model = container.settings.current.understandingModel
        phase = GenPhase.RECOGNIZING
        status = currentStrings.voiceRecognizing
        val job = container.appScope.async {
            runCatching {
                PromptInterpreter.interpret(container.gemini, model, library, preselected, audio = InlineImage("audio/wav", clip.wav))
            }
        }
        scope.launch {
            val out = job.await()
            phase = GenPhase.IDLE
            out.onSuccess { ip ->
                if (ip.isEmpty) {
                    status = currentStrings.genNotUnderstood
                } else {
                    val heard = ip.transcript.ifBlank { draft.text }.trim()
                    draft.text = heard
                    draft.selected = ip.characterIds
                    understood = Understood(heard, ip.characterIds, ip)
                    val names = ip.characterIds.mapNotNull { id -> library.firstOrNull { it.id == id }?.name }
                    status = currentStrings.genHeard(heard) +
                        (if (names.isEmpty()) "" else currentStrings.genHeardCharacters(names.joinToString(" "))) +
                        currentStrings.genHeardHint
                }
            }.onFailure { status = currentStrings.aiGenerateFailed(it.message) }
        }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else status = s.voicePermissionDenied
    }

    fun onMicTap() {
        if (phase == GenPhase.RECORDING) {
            finishRecording()
        } else if (phase == GenPhase.IDLE) {
            if (container.settings.current.apiKey.isBlank()) {
                status = s.aiNeedApiKey
            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                startRecording()
            } else {
                runCatching { micPermission.launch(Manifest.permission.RECORD_AUDIO) }.onFailure { status = s.voicePermissionDenied }
            }
        }
    }

    // A recording stops by itself at the length limit.
    LaunchedEffect(phase) {
        if (phase == GenPhase.RECORDING) {
            delay(VoiceRecorder.MAX_MILLIS)
            finishRecording()
        }
    }

    fun generate() {
        if (phase != GenPhase.IDLE) return
        val currentStrings = s
        if (container.settings.current.apiKey.isBlank()) {
            status = currentStrings.aiNeedApiKey
            return
        }
        val library = characters
        val request = draft.text.trim()
        val chosen = draft.selected.filter { id -> library.any { it.id == id } }
        if (request.isEmpty() && chosen.isEmpty()) {
            status = currentStrings.genNeedRequest
            return
        }
        // Reuse the spoken request's understanding when nothing was edited since.
        val cached = understood?.takeIf { it.text == request && it.characterIds == chosen }?.prompt
        // Clear selected characters immediately so they never bleed into the next generation.
        draft.selected = emptyList()
        understood = null
        val model = container.settings.current.understandingModel
        phase = GenPhase.GENERATING
        result = null
        status = currentStrings.genUnderstanding
        // Runs on the app scope (tracked) so a Back press never frees bitmaps mid-request.
        val job = container.appScope.async {
            val r = runCatching {
                var usedFallback = false
                val ip = when {
                    cached != null -> cached
                    request.isEmpty() -> PromptInterpreter.fallback(request, library, chosen)
                    else -> {
                        val understoodNow = try {
                            PromptInterpreter.interpret(container.gemini, model, library, chosen, typedText = request)
                        } catch (e: GeminiException) {
                            null
                        }
                        if (understoodNow == null || understoodNow.isEmpty) {
                            usedFallback = true
                            PromptInterpreter.fallback(request, library, chosen)
                        } else {
                            understoodNow
                        }
                    }
                }
                val ids = ip.characterIds
                val refs = ids.map { InlineImage("image/jpeg", container.characters.imageFile(it).readBytes()) }
                val prompt = PromptBuilder.scene(PromptInterpreter.expandSubject(ip.subject, ids.size), ids.size, PromptBuilder.Difficulty.EASY)
                val out = container.aiPipeline.run(prompt, strings = currentStrings, references = refs) { _, msg ->
                    scope.launch { status = msg }
                }
                GenResult(out, ip, usedFallback)
            }
            if (disposed.get()) r.getOrNull()?.let { it.output.line.recycle(); it.output.ref?.recycle() }
            r
        }
        ioJobs.track(job)
        scope.launch {
            val out = job.await()
            phase = GenPhase.IDLE
            out.onSuccess { g ->
                result = g
                status = currentStrings.genDone +
                    (if (g.usedFallback) currentStrings.genFallbackNote else "") +
                    (if (!g.output.qcPassed || g.output.ref == null) "\n" + g.output.note else "")
            }.onFailure { status = currentStrings.aiGenerateFailed(it.message) }
        }
    }

    fun save(colorNow: Boolean) {
        val g = result ?: return
        if (phase != GenPhase.IDLE) return
        phase = GenPhase.SAVING
        val currentStrings = s
        val request = draft.text.trim()
        val title = g.prompt.title.ifBlank { request.take(PromptInterpreter.MAX_TITLE_CHARS) }.ifBlank { currentStrings.pickGenerateTitle }
        val job = container.appScope.async {
            runCatching {
                container.pages.saveCustomPage(
                    title, g.output.line, g.output.ref, "ai", g.output.regions,
                    characters = g.prompt.characterIds, prompt = g.prompt.transcript.ifBlank { request },
                    subject = g.prompt.subject,
                )
            }
        }
        ioJobs.track(job)
        scope.launch {
            val page = job.await()
            phase = GenPhase.IDLE
            page.onSuccess {
                draft.reset()
                understood = null
                if (colorNow) {
                    onColorNow(it.id)
                } else {
                    status = currentStrings.genSaved
                    result = null
                }
            }.onFailure { status = currentStrings.aiSaveFailed(it.message) }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EinkIconTextButton(s.back, leading = { tint -> KidIcons.BackArrow(tint, Modifier.size(28.dp)) }) { onBack() }
            Text(s.pickGenerateTitle, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.genCharactersLabel(PromptInterpreter.MAX_CHARACTERS), fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            EinkButton(s.genManage, enabled = !locked, minHeight = 48.dp, fontSize = 15) { onManageCharacters() }
        }
        if (characters.isEmpty()) {
            Text(s.genNoCharacters, fontSize = 15.sp, color = Eink.Muted)
        } else {
            CharacterStrip(container, characters, selected = draft.selected) { c ->
                if (!locked) {
                    if (c.id in draft.selected) {
                        draft.selected = draft.selected - c.id
                    } else if (draft.selected.size >= PromptInterpreter.MAX_CHARACTERS) {
                        status = s.genTooManyCharacters(PromptInterpreter.MAX_CHARACTERS)
                    } else {
                        draft.selected = draft.selected + c.id
                    }
                }
            }
        }
        Text(s.genRequestLabel, fontWeight = FontWeight.ExtraBold)
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.text,
                onValueChange = { draft.text = it },
                enabled = !locked,
                placeholder = { Text(s.genTextPlaceholder) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            MicButton(
                recording = phase == GenPhase.RECORDING,
                enabled = phase == GenPhase.IDLE || phase == GenPhase.RECORDING,
                label = if (phase == GenPhase.RECORDING) s.voiceStop else s.voiceStart,
                modifier = Modifier.width(132.dp).fillMaxHeight(),
            ) { onMicTap() }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.settingsModelLabel, fontWeight = FontWeight.ExtraBold)
            val modelOptions = remember(settings.model) {
                val base = GeminiModels.OPTIONS.map { it.id to it.baseLabel }
                val cur = settings.model.trim()
                if (cur.isNotEmpty() && GeminiModels.OPTIONS.none { it.id == cur }) base + (cur to cur) else base
            }
            EinkSegmented(modelOptions, settings.model, Modifier.weight(1f), fontSize = 14, enabled = !locked) { modelId ->
                container.settings.update { it.copy(model = modelId) }
            }
        }
        EinkButton(
            if (phase == GenPhase.GENERATING) s.aiGenerating else s.genButton,
            Modifier.fillMaxWidth(), selected = true, enabled = !locked,
        ) { generate() }
        status?.let { Text(it, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 4) }

        val g = result
        if (g != null) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PreviewPane(s.aiPreviewLineArt, g.output.line, Modifier.weight(1f))
                PreviewPane(s.aiPreviewRef, g.output.ref, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EinkButton(
                    if (phase == GenPhase.SAVING) s.aiSaving else s.aiSaveAndColor,
                    Modifier.weight(2f), selected = true, enabled = !locked,
                ) { save(true) }
                EinkButton(s.aiSaveOnly, Modifier.weight(1f), enabled = !locked) { save(false) }
            }
        } else {
            Box(Modifier.weight(1f))
        }
    }
}

@Composable
private fun MicButton(recording: Boolean, enabled: Boolean, label: String, modifier: Modifier, onClick: () -> Unit) {
    val fg = if (!enabled) Eink.Muted else if (recording) Eink.White else Eink.Ink
    Column(
        modifier
            .background(if (recording) Eink.Ink else Eink.White, Eink.Shape)
            .border(Eink.Border, if (enabled) Eink.Ink else Eink.Muted, Eink.Shape)
            .einkClick(enabled, onClick)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KidIcons.Mic(fg, Modifier.size(52.dp))
        Text(label, color = fg, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun PreviewPane(title: String, bmp: Bitmap?, modifier: Modifier) {
    val s = LocalAppStrings.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        Box(Modifier.fillMaxSize().border(Eink.Border, Eink.Ink, Eink.Shape).padding(4.dp), contentAlignment = Alignment.Center) {
            if (bmp != null) {
                Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            } else {
                Text(s.aiNoRef, color = Eink.Muted)
            }
        }
    }
}
