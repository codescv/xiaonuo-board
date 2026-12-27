package dev.xiaonuoboard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import dev.xiaonuoboard.app.data.CanvasMode
import dev.xiaonuoboard.app.data.CrashLogRecorder
import dev.xiaonuoboard.app.data.DiagLogcatMirror
import dev.xiaonuoboard.app.eink.BooxSdkMode
import dev.xiaonuoboard.app.eink.DiagLog
import dev.xiaonuoboard.app.eink.EinkMode
import dev.xiaonuoboard.app.eink.OnyxEinkBridge
import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppStrings
import dev.xiaonuoboard.app.i18n.LocalAppStrings
import dev.xiaonuoboard.app.ui.CanvasScreen
import dev.xiaonuoboard.app.ui.CharactersScreen
import dev.xiaonuoboard.app.ui.DataManageTab
import dev.xiaonuoboard.app.ui.Eink
import dev.xiaonuoboard.app.ui.GenerateDraft
import dev.xiaonuoboard.app.ui.GenerateScreen
import dev.xiaonuoboard.app.ui.HomeBottomTabs
import dev.xiaonuoboard.app.ui.HomeScreen
import dev.xiaonuoboard.app.ui.HomeTab
import dev.xiaonuoboard.app.ui.PagePickerScreen
import dev.xiaonuoboard.app.ui.ParentGateDialog
import dev.xiaonuoboard.app.ui.SettingsScreen
import dev.xiaonuoboard.app.ui.WritingCanvasScreen
import dev.xiaonuoboard.app.ui.WritingTabScreen
import dev.xiaonuoboard.app.ui.XiaonuoTheme
import dev.xiaonuoboard.app.update.UpdateUiState
import java.util.Locale

/** Simple, animation-free navigation (no transitions → no E-Ink ghosting). */
sealed interface Screen {
    data object Home : Screen
    data class Canvas(
        val pageId: String,
        val artworkId: String?,
        val mode: CanvasMode = CanvasMode.COLORING,
        val fresh: Boolean = false,
    ) : Screen
    /** Full-width handwriting practice sheet for one card in a writing pack. */
    data class Writing(
        val packId: String,
        val cardId: String,
    ) : Screen
    /** Choose a saved AI picture, or make a new one. */
    data object PagePicker : Screen
    data object Generate : Screen
    /** Data management: reference characters & generated/imported pictures. */
    data class Characters(val tab: DataManageTab = DataManageTab.CHARACTERS) : Screen
    data object Settings : Screen
}

class MainActivity : ComponentActivity() {

    private val container by lazy { AppContainer(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Debug builds only: live, redacted DiagLog mirror (`adb logcat -s XiaonuoDiag`).
        if (BuildConfig.DEBUG) DiagLogcatMirror.install()
        CrashLogRecorder.install(applicationContext, DiagLog.ringBuffer())
        // Sync saved UI language; BOOX SDK starts OFF and is enabled in Drawing & Writing modes.
        AppI18n.setLanguage(container.settings.current.language)
        OnyxEinkBridge.setSdkMode(BooxSdkMode.OFF)
        DiagLog.log(DiagLog.APP) {
            "launch v=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) lang=${container.settings.current.language.storageKey}"
        }
        // BOOX only (no-op elsewhere): hidden-API exemption + Onyx SDK init + EPD / stylus probe,
        // before any canvas creates a TouchHelper.
        OnyxEinkBridge.init(this)
        OnyxEinkBridge.enablePost(window.decorView, 1)
        container.updater.checkOnStartupIfDue()
        setContent {
            XiaonuoTheme { XiaonuoApp(container) }
        }
    }

    override fun onResume() {
        super.onResume()
        container.updater.onHostResume(this)
        // BOOX EAC re-applies FW mode 2308 on onActivityTopResumed; clear it when FULL SDK is active.
        window.decorView.post {
            if (OnyxEinkBridge.sdkMode == BooxSdkMode.FULL) {
                OnyxEinkBridge.clearAppScopeUpdate(refresh = false)
            }
        }
    }
}

@Composable
fun XiaonuoApp(container: AppContainer) {
    var stack by remember { mutableStateOf(listOf<Screen>(Screen.Home)) }
    var homeTab by remember { mutableStateOf(HomeTab.COLORING) }
    var settingsUnlocked by remember { mutableStateOf(false) }
    var showParentGateForSettingsTab by remember { mutableStateOf(false) }
    val generateDraft = remember { GenerateDraft() }
    val settings by container.settings.settings.collectAsState()
    val updateState by container.updater.state.collectAsState()
    val hasUpdate = updateState is UpdateUiState.Available || updateState is UpdateUiState.Ready
    val config = LocalConfiguration.current
    val systemLocale = remember(config) {
        val list = config.locales
        if (!list.isEmpty) list[0] else Locale.getDefault()
    }
    val resolvedLanguage = remember(settings.language, systemLocale) {
        settings.language.resolve(systemLocale)
    }
    val strings = remember(resolvedLanguage) { AppStrings.forLanguage(resolvedLanguage) }
    SideEffect { AppI18n.setResolved(resolvedLanguage) }

    val screen = stack.last()

    fun push(s: Screen) { stack = stack + s }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun replaceTop(s: Screen) { stack = stack.dropLast(1) + s }

    /**
     * A picture was chosen in the picker / made on the generate screen: leave those screens (and the
     * canvas they were opened from) for a new blank work of [pageId]; the same picture just returns.
     */
    fun openPicked(pageId: String) {
        val base = stack.takeWhile { it !is Screen.Canvas && it != Screen.PagePicker && it != Screen.Generate }
        val from = stack.firstOrNull { it is Screen.Canvas } as? Screen.Canvas
        val mode = from?.mode ?: CanvasMode.COLORING
        stack = if (from != null && from.pageId == pageId) base + from else base + Screen.Canvas(pageId, null, mode = mode, fresh = true)
    }

    val view = LocalView.current
    val useRawBooxSdk = (screen is Screen.Canvas && screen.mode == CanvasMode.DRAWING) || screen is Screen.Writing
    val desiredSdkMode = if (useRawBooxSdk) BooxSdkMode.FULL else BooxSdkMode.OFF
    // A canvas keeps its identity when its first auto-save assigns an artworkId (Screen.Canvas is
    // replaced in place): no root refresh then, it could land mid-stroke under the BOOX pen layer.
    val screenKey: Any = when (screen) {
        is Screen.Canvas -> "canvas:${screen.pageId}:${screen.mode}"
        is Screen.Writing -> "writing:${screen.packId}:${screen.cardId}"
        Screen.Home -> "home:${homeTab.name}"
        else -> screen
    }
    LaunchedEffect(screenKey, desiredSdkMode) {
        OnyxEinkBridge.setSdkMode(desiredSdkMode)
        OnyxEinkBridge.enablePostGlobal(1)
        OnyxEinkBridge.enablePost(view, 1)
        if (useRawBooxSdk) {
            // Keep the shared Compose host out of slow REGAL while the SurfaceView canvas manages
            // its own EPD waveforms; do not issue a root REGAL refresh over the SurfaceView.
            OnyxEinkBridge.setViewDefaultMode(view, EinkMode.NORMAL)
        }
    }

    BackHandler(enabled = stack.size > 1 || (screen == Screen.Home && homeTab != HomeTab.COLORING)) {
        if (stack.size > 1) {
            pop()
        } else if (homeTab != HomeTab.COLORING) {
            homeTab = HomeTab.COLORING
            settingsUnlocked = false
        }
    }

    CompositionLocalProvider(LocalAppStrings provides strings) {
        Box(Modifier.fillMaxSize().background(Eink.Paper).safeDrawingPadding()) {
            when (screen) {
                Screen.Home -> Column(Modifier.fillMaxSize()) {
                    when (homeTab) {
                        HomeTab.COLORING -> HomeScreen(
                            container = container,
                            modifier = Modifier.weight(1f),
                            onNewWork = { push(Screen.PagePicker) },
                            onContinueColoring = { art ->
                                push(Screen.Canvas(art.pageId, art.id, mode = CanvasMode.COLORING))
                            },
                            onContinueDrawing = { art ->
                                push(Screen.Canvas(art.pageId, art.id, mode = CanvasMode.DRAWING))
                            },
                            onOpenCharacters = { push(Screen.Characters()) },
                        )
                        HomeTab.WRITING -> WritingTabScreen(
                            container = container,
                            modifier = Modifier.weight(1f),
                            onOpenCard = { packId, cardId ->
                                push(Screen.Writing(packId, cardId))
                            },
                        )
                        HomeTab.SETTINGS -> SettingsScreen(
                            container = container,
                            modifier = Modifier.weight(1f),
                            showBackButton = false,
                        )
                    }
                    HomeBottomTabs(
                        selected = homeTab,
                        hasUpdate = hasUpdate,
                        onSelect = { targetTab ->
                            if (targetTab == HomeTab.SETTINGS) {
                                if (settingsUnlocked) {
                                    homeTab = HomeTab.SETTINGS
                                } else {
                                    showParentGateForSettingsTab = true
                                }
                            } else {
                                homeTab = targetTab
                                settingsUnlocked = false
                            }
                        },
                    )
                }
                is Screen.Canvas -> key(screen.pageId, screen.mode) {
                    CanvasScreen(
                        container = container,
                        pageId = screen.pageId,
                        artworkId = screen.artworkId,
                        mode = screen.mode,
                        onArtworkCreated = { id -> replaceTop(screen.copy(artworkId = id, fresh = false)) },
                        onSwitchMode = { newMode, currentId ->
                            val id = currentId ?: screen.artworkId
                            replaceTop(
                                Screen.Canvas(
                                    pageId = screen.pageId,
                                    artworkId = id,
                                    mode = newMode,
                                    fresh = id == null,
                                ),
                            )
                        },
                        onChangePicture = { push(Screen.PagePicker) },
                        onBack = { pop() },
                    )
                }
                is Screen.Writing -> key(screen.packId, screen.cardId, settings.writingIllustrationFormat) {
                    WritingCanvasScreen(
                        container = container,
                        packId = screen.packId,
                        cardId = screen.cardId,
                        onOpenCard = { nextCardId -> replaceTop(Screen.Writing(screen.packId, nextCardId)) },
                        onBack = { pop() },
                    )
                }
                Screen.PagePicker -> PagePickerScreen(
                    container = container,
                    currentPageId = (stack.getOrNull(stack.size - 2) as? Screen.Canvas)?.pageId,
                    onBack = { pop() },
                    onPick = { pageId -> openPicked(pageId) },
                    onGenerate = { generateDraft.reset(); push(Screen.Generate) },
                )
                Screen.Generate -> GenerateScreen(
                    container = container,
                    draft = generateDraft,
                    onBack = { pop() },
                    onManageCharacters = { push(Screen.Characters(DataManageTab.CHARACTERS)) },
                    onColorNow = { pageId -> openPicked(pageId) },
                )
                is Screen.Characters -> CharactersScreen(
                    container = container,
                    tab = screen.tab,
                    onTabChange = { nextTab -> replaceTop(Screen.Characters(nextTab)) },
                    onGeneratePicture = {
                        val prevGen = stack.indexOfLast { it is Screen.Generate }
                        if (prevGen >= 0) {
                            stack = stack.take(prevGen + 1)
                        } else {
                            generateDraft.reset()
                            push(Screen.Generate)
                        }
                    },
                    onBack = { pop() },
                )
                Screen.Settings -> SettingsScreen(
                    container = container,
                    onBack = { pop() },
                )
            }
            if (showParentGateForSettingsTab) {
                ParentGateDialog(
                    onDismiss = { showParentGateForSettingsTab = false },
                    onUnlocked = {
                        showParentGateForSettingsTab = false
                        settingsUnlocked = true
                        homeTab = HomeTab.SETTINGS
                    },
                )
            }
        }
    }
}
