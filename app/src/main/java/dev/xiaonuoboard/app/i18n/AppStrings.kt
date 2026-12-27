package dev.xiaonuoboard.app.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import dev.xiaonuoboard.app.ai.PromptBuilder
import dev.xiaonuoboard.app.eink.BooxSdkMode
import dev.xiaonuoboard.app.eink.EinkMode
import dev.xiaonuoboard.app.engine.BrushSize

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { EnStrings }

/**
 * Complete single-language UI string table for XiaonuoBoard (`zh`, `en`, `ja`).
 * Every field is non-nullable so the compiler guarantees 100% key parity across all locales.
 */
interface AppStrings {

    val language: ResolvedLanguage

    // App & Common
    val appName: String
    val back: String
    val backArrow: String
    val close: String
    val cancel: String
    val ok: String
    val delete: String
    val save: String
    val useLabel: String
    val show: String
    val hide: String

    // Home screen
    val homeSubtitle: String
    val homeUpdateBadge: String
    val pagerPrev: String
    val pagerNext: String
    val pagerInfoTemplate: String // %1$d current, %2$d pages, %3$d total
    val badgeCompleted: String
    val badgeDrawing: String

    // Home 3-Tab navigation & Writing Practice
    val homeTabColoring: String
    val homeTabWriting: String
    val homeTabSettings: String
    val writingTitle: String
    val writingSubtitle: String
    val writingPackCardsTemplate: String // %1$s = title, %2$d = count
    val writingImportPack: String
    val writingImportPackOkTemplate: String // %s = pack title
    val writingImportPackFailedTemplate: String // %s = error
    val writingFormatVector: String
    val writingFormatPng: String
    val writingPracticedBadge: String
    val writingScoreBadgeTemplate: String // %d = score
    val writingDemoBadge: String
    val writingRowUpperTemplate: String // %s = upper
    val writingRowLowerTemplate: String // %s = lower
    val writingRowComboTemplate: String // %s = pair
    val writingRowPracticeMoreTemplate: String // %s = char
    val writingRowFreeSectionTemplate: String // %s = char
    val writingRowGuidedHint: String
    val writingRowMidlineHint: String
    val writingRowFreeHint: String
    val writingTryYourselfTemplate: String // %s = char
    val writingGradeButton: String
    val writingGradeTitle: String
    val writingGradePointsTemplate: String // %d = score
    val writingGradeNeatnessTemplate: String // %d = pct
    val writingGradeCoverageTemplate: String // %d = pct
    val writingGradeAttemptedTemplate: String // %1$d = attempted, %2$d = total
    val writingGradeFreeBonus: String
    val writingGradeEmpty: String
    val writingGradeFeedbackExcellent: String
    val writingGradeFeedbackGreat: String
    val writingGradeFeedbackGoodMore: String
    val writingGradeFeedbackStayInside: String
    val writingGradeFeedbackFullStrokes: String
    val writingGradeFeedbackKeepTrying: String
    val writingContinueBtn: String
    val writingPrevCard: String
    val writingNextCard: String

    // Parent Gate Dialog
    val parentGateTitle: String
    val parentGatePromptTemplate: String // %s = "a × b = ?"
    val parentGateWrong: String
    val parentGateLongPress: String

    // Canvas screen
    val canvasLoadError: String
    val canvasLoading: String
    val canvasCelebration: String
    val canvasNothingToUndo: String
    val canvasExportingPng: String
    val canvasExportSuccessTemplate: String // %s = location
    val exportFailedTemplate: String // %s = error
    val canvasConfirmReset: String
    val canvasModeColoring: String
    val canvasModeDrawing: String
    val cdSwitchCanvasMode: String
    val brushThin: String
    val brushMedium: String
    val brushThick: String

    // Gallery screen
    val galleryDatePattern: String
    val galleryInProgressTemplate: String // %d = percent
    val galleryStatusExported: String
    val galleryStatusAutosaved: String
    val galleryContinue: String
    val galleryContinueDrawing: String
    val galleryFreshCopy: String
    val galleryExportPng: String
    val galleryExporting: String
    val galleryMissingFile: String
    val galleryExportedTemplate: String // %s = location
    val galleryConfirmDelete: String

    // AI Workshop screen
    val aiNeedApiKey: String
    val aiGenerateFailedTemplate: String // %s = error
    val aiSaveFailedTemplate: String // %s = error
    val aiGenerating: String
    val aiPreviewLineArt: String
    val aiPreviewRef: String
    val aiSaving: String
    val aiSaveAndColor: String
    val aiSaveOnly: String
    val aiNoRef: String
    val promptDifficultyEasy: String
    val promptDifficultyStandard: String

    val homeCharacters: String
    val dataManageTitle: String
    val dataTabPicturesTemplate: String // %d = count
    val dataPicturesEmpty: String
    val dataSourceAi: String
    val dataSourceImported: String
    val dataGeneratePicture: String
    val dataPictureImportedTemplate: String // %s = title
    val homeNewWorkTitle: String
    val homeNewWorkSubtitle: String
    val homeWorksTitleTemplate: String // %d = count

    // Reference characters, picture picker, generate screen & voice
    val charsTitleTemplate: String // %d = count
    val charsAdd: String
    val charsEmpty: String
    val charsNameTitle: String
    val charsNamePlaceholder: String
    val charsNameTaken: String
    val charsNameBlank: String
    val charsRename: String
    val charsImporting: String
    val charsImportFailedTemplate: String // %s = error
    val charsImportedTemplate: String // %d = count
    val charsPickerUnavailable: String
    val pickTitle: String
    val pickFilterAll: String
    val pickGenerateTitle: String
    val pickGenerateSubtitle: String
    val pickImportTitle: String
    val pickImportSubtitle: String
    val pickEmptyFiltered: String
    val genCharactersLabelTemplate: String // %d = max characters
    val genManage: String
    val genNoCharacters: String
    val genRequestLabel: String
    val genTextPlaceholder: String
    val genTooManyCharactersTemplate: String // %d = max characters
    val genNeedRequest: String
    val genButton: String
    val genUnderstanding: String
    val genNotUnderstood: String
    val genHeardTemplate: String // %s = transcript
    val genHeardCharactersTemplate: String // %s = character names
    val genHeardHint: String
    val genDone: String
    val genFallbackNote: String
    val genSaved: String
    val voiceStart: String
    val voiceStop: String
    val voiceListening: String
    val voiceRecognizing: String
    val voicePermissionDenied: String
    val voiceMicFailed: String
    val voiceTooQuiet: String
    val settingsUnderstandingModelLabel: String
    val settingsUnderstandingModelDesc: String
    val cdMic: String

    // AI Pipeline & Gemini Client
    val aiStep1GenerateLine: String
    val aiStep2Sanitize: String
    val aiStep3Colorize: String
    val aiDecodeLineError: String
    val aiLineQcNoteTemplate: String // %d = regions
    val aiRefFailedSuffixTemplate: String // %s = error
    val aiImportNoteTemplate: String // %d = regions
    val geminiDefaultSuffix: String
    val geminiNoImageReturnedTemplate: String // %s = text
    val geminiMissingApiKeySettings: String
    val geminiMissingApiKeyShort: String
    val geminiNetworkFailedTemplate: String // %s = error
    val geminiParseFailed: String
    val geminiSafetyBlockedTemplate: String // %s = reason
    val geminiMissingCandidates: String
    val geminiCorruptImage: String
    val geminiEmptyImage: String
    val geminiConnectSuccessTemplate: String // %s = model name
    val geminiInvalidBaseUrlTemplate: String // %s = url
    val geminiInvalidApiKeyChars: String
    val geminiHttp400: String
    val geminiHttp401_403: String
    val geminiHttp404: String
    val geminiHttp429: String
    val geminiHttp5xx: String
    val geminiHttpOther: String

    // Settings screen
    val settingsTitle: String
    val settingsVersionEditionTemplate: String // %s = version
    val settingsLanguageTitle: String
    val settingsLanguageDesc: String
    val languageSystem: String
    val settingsGeminiTitle: String
    val settingsApiKeyLabel: String
    val settingsBaseUrlLabel: String
    val settingsApiModeLabel: String
    val settingsApiModeGemini: String
    val settingsApiModeVertex: String
    val settingsApiModeDesc: String
    val settingsModelLabel: String
    val settingsCustomModelPlaceholder: String
    val settingsSaved: String
    val settingsTestConnectivity: String
    val settingsTesting: String
    val settingsBooxCardTitle: String
    val settingsOnyxDeviceTemplate: String // %s = device detail
    val settingsBooxSdkModeTitle: String
    val settingsBooxSdkOff: String
    val settingsBooxSdkEpdOnly: String
    val settingsBooxSdkFull: String
    val settingsBooxSdkDesc: String
    val settingsBooxAutoDesc: String
    val settingsRefreshModeTitle: String
    val settingsRefreshRegalRec: String
    val settingsSoundTitle: String
    val settingsSoundOff: String
    val settingsSoundOn: String
    val settingsPalmRejectionTitle: String
    val settingsInputBoth: String
    val settingsInputStylusOnly: String
    val settingsStayInsideTitle: String
    val settingsStayInsideOn: String
    val settingsStayInsideOff: String
    val settingsImportTitle: String
    val settingsImportDesc: String
    val settingsImportButton: String
    val settingsImportBusy: String
    val settingsImportDecodeError: String
    val settingsImportTitleTemplate: String // %s = id suffix
    val settingsImportFailedTemplate: String // %s = error
    val settingsDiagTitle: String
    val settingsDiagDescTemplate: String // %1$d capacity, %2$d count
    val settingsDiagExport: String
    val settingsDiagExporting: String
    val settingsDiagExportOkTemplate: String // %1$d entries, %2$s location
    val settingsDiagExportFailedTemplate: String // %s = error
    val settingsDiagShare: String
    val settingsDiagShareOkTemplate: String // %1$d entries, %2$s location
    val settingsDiagShareLaunchFailedTemplate: String // %s = error
    val settingsDiagShareFailedTemplate: String // %s = error
    val diagCreateFileFailed: String
    val diagWriteFailed: String
    val diagShareChooserTitle: String
    val galleryCreateFileFailed: String
    val galleryWriteFailed: String

    // Agent Feedback
    val feedbackCardTitle: String
    val feedbackSubtitleUnset: String
    val feedbackSubtitleConfiguredTemplate: String // %s = email
    val feedbackOpenButton: String
    val feedbackDialogTitle: String
    val feedbackSubjectPreviewTemplate: String // %s = subject
    val feedbackEmailLabel: String
    val feedbackEmailInvalid: String
    val feedbackEmailSaved: String
    val feedbackEmailCleared: String
    val feedbackSaveEmailButton: String
    val feedbackSummaryLabel: String
    val feedbackSummaryPlaceholder: String
    val feedbackDetailsLabel: String
    val feedbackDetailsPlaceholder: String
    val feedbackContentRequired: String
    val feedbackAddImage: String
    val feedbackChangeImage: String
    val feedbackRemoveImage: String
    val feedbackIncludeLogsTitle: String
    val feedbackIncludeLogsDesc: String
    val feedbackToggleOn: String
    val feedbackToggleOff: String
    val feedbackSendButton: String
    val feedbackSending: String
    val feedbackChooserTitle: String
    val feedbackNoEmailApp: String
    val feedbackImageAttachFailed: String
    val feedbackDefaultSummary: String
    val feedbackImageOnlySummary: String

    // BOOX / E-Ink Bridge & Raw Drawing
    val einkModeNormal: String
    val einkModeRegal: String
    val einkModeFast: String
    val einkModeFull: String
    val booxSdkModeOffShort: String
    val booxSdkModeEpdOnlyShort: String
    val booxSdkModeFullShort: String
    val booxStatusNotBooxTemplate: String // %1$s manufacturer, %2$s model
    val booxStatusSdkDisabledTemplate: String // %s model
    val booxStatusSdkFailedTemplate: String // %s reason
    val booxStatusUninitialized: String
    val booxStatusEpdTouchHelperTemplate: String // %1$s model, %2$s sdk versions
    val booxStatusEpdOnlyReason: String
    val booxStatusNoStylusReason: String
    val booxStatusEpdTemplate: String // %1$s model, %2$s why
    val booxTouchHelperMissedTemplate: String // %d max misses

    // OTA Update Card & UpdateManager / ApkValidator
    val otaTitle: String
    val otaCurrentVersionTemplate: String // %s version
    val otaIdleDesc: String
    val otaCheckButton: String
    val otaChecking: String
    val otaUpToDateTemplate: String // %s version
    val otaRecheckButton: String
    val otaAvailableTemplate: String // %1$s tag, %2$s size suffix
    val otaDownloadInstallButton: String
    val otaReleasePageButton: String
    val otaDownloadingPctTemplate: String // %1$s tag, %2$d pct, %3$s dlMb, %4$s totMb, %5$s spd
    val otaDownloadingNoPctTemplate: String // %1$s tag, %2$s dlMb, %3$s totMb, %4$s spd
    val otaCancelDownloadButton: String
    val otaVerifying: String
    val otaReadyTemplate: String // %s tag
    val otaInstallNowTemplate: String // %s tag
    val otaRetryButton: String
    val otaInstallerLaunched: String
    val otaUnknownSourcesHint: String
    val updateApkReadInstalledFailed: String
    val updateApkParseFailed: String
    val updateApkPackageMismatchTemplate: String // %s package
    val updateApkDowngradeTemplate: String // %1$d archive, %2$d installed
    val updateApkSignatureMismatch: String
    val updateFoundNoAssetTemplate: String // %s tag
    val updateCheckFailed: String
    val updateDownloadFailed: String
    val updateNoVerifiedApk: String
    val updateCachedApkCleared: String
    val updateApkMissing: String
    val updateLaunchInstallerFailed: String
    val updateErrRateLimited: String
    val updateErrVerifyFailed: String
    val updateErrInsecureUrl: String
    val updateErrTimeout: String
    val updateErrNotFound: String
    val updateErrNoAsset: String
    val updateErrCorruptDownload: String
    val updateErrBadJson: String
    val updateErrCancelled: String
    val updateErrNetwork: String
    val updateErrCannotReachGithub: String

    // Palette crayon names
    val crayons: Map<String, String>

    // Content descriptions (KidIcons & CanvasScreen)
    val cdBack: String
    val cdCrayon: String
    val cdPaintBucket: String
    val cdEraser: String
    val cdClipLocked: String
    val cdClipUnlocked: String
    val cdUndo: String
    val cdClearGhosting: String
    val cdSaveExport: String
    val cdResetCanvas: String
    val cdStylusOnly: String
    val cdFingerAndStylus: String
    val cdCollapseMoreColors: String
    val cdExpandMoreColors: String
    val cdShowRef: String
    val cdRefImage: String
    val cdParentLock: String
    val cdParentSettings: String
    val cdNewVersion: String
    val cdMyWorks: String
    val cdStar: String
    val cdPrevPage: String
    val cdNextPage: String
    val cdNewColoringPage: String
    val cdBackspace: String

    fun brushSizeLabel(size: BrushSize): String = when (size) {
        BrushSize.THIN -> brushThin
        BrushSize.MEDIUM -> brushMedium
        BrushSize.THICK -> brushThick
    }

    fun einkModeLabel(mode: EinkMode): String = when (mode) {
        EinkMode.NORMAL -> einkModeNormal
        EinkMode.REGAL -> einkModeRegal
        EinkMode.FAST -> einkModeFast
        EinkMode.FULL -> einkModeFull
    }

    fun booxSdkModeLabel(mode: BooxSdkMode): String = when (mode) {
        BooxSdkMode.OFF -> booxSdkModeOffShort
        BooxSdkMode.EPD_ONLY -> booxSdkModeEpdOnlyShort
        BooxSdkMode.FULL -> booxSdkModeFullShort
    }

    fun promptDifficultyLabel(d: PromptBuilder.Difficulty): String = when (d) {
        PromptBuilder.Difficulty.EASY -> promptDifficultyEasy
        PromptBuilder.Difficulty.STANDARD -> promptDifficultyStandard
    }

    fun crayonName(id: String): String = crayons[id] ?: id

    fun pagerInfo(current: Int, pageCount: Int, total: Int): String =
        String.format(language.toLocale(), pagerInfoTemplate, current, pageCount, total)

    fun parentGatePrompt(question: String): String = String.format(language.toLocale(), parentGatePromptTemplate, question)
    fun canvasExportSuccess(where: String): String = String.format(language.toLocale(), canvasExportSuccessTemplate, where)
    fun exportFailed(msg: String?): String = String.format(language.toLocale(), exportFailedTemplate, msg.orEmpty())
    fun galleryInProgress(pct: Int): String = String.format(language.toLocale(), galleryInProgressTemplate, pct)
    fun galleryExported(where: String): String = String.format(language.toLocale(), galleryExportedTemplate, where)
    fun aiGenerateFailed(msg: String?): String = String.format(language.toLocale(), aiGenerateFailedTemplate, msg.orEmpty())
    fun aiSaveFailed(msg: String?): String = String.format(language.toLocale(), aiSaveFailedTemplate, msg.orEmpty())
    fun aiLineQcNote(regions: Int): String = String.format(language.toLocale(), aiLineQcNoteTemplate, regions)
    fun aiRefFailedSuffix(msg: String?): String = String.format(language.toLocale(), aiRefFailedSuffixTemplate, msg.orEmpty())
    fun aiImportNote(regions: Int): String = String.format(language.toLocale(), aiImportNoteTemplate, regions)
    fun geminiNoImageReturned(text: String): String = String.format(language.toLocale(), geminiNoImageReturnedTemplate, text)
    fun geminiNetworkFailed(msg: String?): String = String.format(language.toLocale(), geminiNetworkFailedTemplate, msg.orEmpty())
    fun geminiSafetyBlocked(reason: String): String = String.format(language.toLocale(), geminiSafetyBlockedTemplate, reason)
    fun geminiConnectSuccess(name: String): String = String.format(language.toLocale(), geminiConnectSuccessTemplate, name)
    fun geminiInvalidBaseUrl(url: String): String = String.format(language.toLocale(), geminiInvalidBaseUrlTemplate, url)
    fun settingsVersionEdition(version: String): String = String.format(language.toLocale(), settingsVersionEditionTemplate, version)
    fun settingsOnyxDevice(detail: String): String = String.format(language.toLocale(), settingsOnyxDeviceTemplate, detail)
    fun settingsImportTitle(suffix: String): String = String.format(language.toLocale(), settingsImportTitleTemplate, suffix)
    fun settingsImportFailed(msg: String?): String = String.format(language.toLocale(), settingsImportFailedTemplate, msg.orEmpty())
    fun settingsDiagDesc(capacity: Int, count: Int): String = String.format(language.toLocale(), settingsDiagDescTemplate, capacity, count)
    fun settingsDiagExportOk(entries: Int, location: String): String = String.format(language.toLocale(), settingsDiagExportOkTemplate, entries, location)
    fun settingsDiagExportFailed(msg: String?): String = String.format(language.toLocale(), settingsDiagExportFailedTemplate, msg.orEmpty())
    fun settingsDiagShareOk(entries: Int, location: String): String = String.format(language.toLocale(), settingsDiagShareOkTemplate, entries, location)
    fun settingsDiagShareLaunchFailed(msg: String?): String = String.format(language.toLocale(), settingsDiagShareLaunchFailedTemplate, msg.orEmpty())
    fun settingsDiagShareFailed(msg: String?): String = String.format(language.toLocale(), settingsDiagShareFailedTemplate, msg.orEmpty())
    fun feedbackSubtitleConfigured(email: String): String = String.format(language.toLocale(), feedbackSubtitleConfiguredTemplate, email)
    fun feedbackSubjectPreview(subject: String): String = String.format(language.toLocale(), feedbackSubjectPreviewTemplate, subject)
    fun booxStatusNotBoox(manufacturer: String, model: String): String =
        String.format(language.toLocale(), booxStatusNotBooxTemplate, manufacturer, model)
    fun booxStatusSdkDisabled(model: String): String = String.format(language.toLocale(), booxStatusSdkDisabledTemplate, model)
    fun booxStatusSdkFailed(reason: String): String = String.format(language.toLocale(), booxStatusSdkFailedTemplate, reason)
    fun booxStatusEpdTouchHelper(model: String, sdkVersions: String): String =
        String.format(language.toLocale(), booxStatusEpdTouchHelperTemplate, model, sdkVersions)
    fun booxStatusEpd(model: String, why: String): String = String.format(language.toLocale(), booxStatusEpdTemplate, model, why)
    fun booxTouchHelperMissedStrokes(maxMisses: Int): String = String.format(language.toLocale(), booxTouchHelperMissedTemplate, maxMisses)
    fun otaCurrentVersion(version: String): String = String.format(language.toLocale(), otaCurrentVersionTemplate, version)
    fun otaUpToDate(version: String): String = String.format(language.toLocale(), otaUpToDateTemplate, version)
    fun otaAvailable(tag: String, sizeSuffix: String): String = String.format(language.toLocale(), otaAvailableTemplate, tag, sizeSuffix)
    fun otaDownloadingPct(tag: String, pct: Int, dlMb: String, totMb: String, spd: String): String =
        String.format(language.toLocale(), otaDownloadingPctTemplate, tag, pct, dlMb, totMb, spd)
    fun otaDownloadingNoPct(tag: String, dlMb: String, totMb: String, spd: String): String =
        String.format(language.toLocale(), otaDownloadingNoPctTemplate, tag, dlMb, totMb, spd)
    fun otaReady(tag: String): String = String.format(language.toLocale(), otaReadyTemplate, tag)
    fun otaInstallNow(tag: String): String = String.format(language.toLocale(), otaInstallNowTemplate, tag)
    fun updateApkPackageMismatch(pkg: String?): String = String.format(language.toLocale(), updateApkPackageMismatchTemplate, pkg.orEmpty())
    fun updateApkDowngrade(archiveCode: Long, installedCode: Long): String =
        String.format(language.toLocale(), updateApkDowngradeTemplate, archiveCode, installedCode)
    fun updateFoundNoAsset(tag: String): String = String.format(language.toLocale(), updateFoundNoAssetTemplate, tag)

    fun homeWorksTitle(count: Int): String = String.format(language.toLocale(), homeWorksTitleTemplate, count)
    fun dataTabPictures(count: Int): String = String.format(language.toLocale(), dataTabPicturesTemplate, count)
    fun dataPictureImported(title: String): String = String.format(language.toLocale(), dataPictureImportedTemplate, title)
    fun charsTitle(count: Int): String = String.format(language.toLocale(), charsTitleTemplate, count)
    fun charsImportFailed(msg: String?): String = String.format(language.toLocale(), charsImportFailedTemplate, msg.orEmpty())
    fun charsImported(count: Int): String = String.format(language.toLocale(), charsImportedTemplate, count)
    fun genCharactersLabel(max: Int): String = String.format(language.toLocale(), genCharactersLabelTemplate, max)
    fun genTooManyCharacters(max: Int): String = String.format(language.toLocale(), genTooManyCharactersTemplate, max)
    fun genHeard(text: String): String = String.format(language.toLocale(), genHeardTemplate, text)
    fun genHeardCharacters(names: String): String = String.format(language.toLocale(), genHeardCharactersTemplate, names)

    fun writingPackCards(title: String, count: Int): String = String.format(language.toLocale(), writingPackCardsTemplate, title, count)
    fun writingImportPackOk(title: String): String = String.format(language.toLocale(), writingImportPackOkTemplate, title)
    fun writingImportPackFailed(msg: String?): String = String.format(language.toLocale(), writingImportPackFailedTemplate, msg.orEmpty())
    fun writingScoreBadge(score: Int): String = String.format(language.toLocale(), writingScoreBadgeTemplate, score)
    fun writingRowUpper(ch: String): String = String.format(language.toLocale(), writingRowUpperTemplate, ch)
    fun writingRowLower(ch: String): String = String.format(language.toLocale(), writingRowLowerTemplate, ch)
    fun writingRowCombo(pair: String): String = String.format(language.toLocale(), writingRowComboTemplate, pair)
    fun writingRowPracticeMore(ch: String): String = String.format(language.toLocale(), writingRowPracticeMoreTemplate, ch)
    fun writingRowFreeSection(ch: String): String = String.format(language.toLocale(), writingRowFreeSectionTemplate, ch)
    fun writingTryYourself(text: String): String = String.format(language.toLocale(), writingTryYourselfTemplate, text)
    fun writingGradePoints(score: Int): String = String.format(language.toLocale(), writingGradePointsTemplate, score)
    fun writingGradeNeatness(pct: Int): String = String.format(language.toLocale(), writingGradeNeatnessTemplate, pct)
    fun writingGradeCoverage(pct: Int): String = String.format(language.toLocale(), writingGradeCoverageTemplate, pct)
    fun writingGradeAttempted(done: Int, total: Int): String = String.format(language.toLocale(), writingGradeAttemptedTemplate, done, total)

    /** Flattens every string entry (properties, maps, lists) into a keyed map for parity & leak tests. */
    fun allEntries(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val getters = AppStrings::class.java.declaredMethods
            .filter { it.name.startsWith("get") && it.parameterCount == 0 }
            .sortedBy { it.name }
        for (m in getters) {
            val propName = m.name.removePrefix("get").replaceFirstChar { it.lowercaseChar() }
            when (val v = m.invoke(this)) {
                is String -> out[propName] = v
                is Map<*, *> -> v.forEach { (k, mv) -> if (mv is String) out["$propName.$k"] = mv }
                is List<*> -> v.forEachIndexed { i, lv -> if (lv is String) out["$propName[$i]"] = lv }
            }
        }
        return out
    }

    companion object {
        fun forLanguage(lang: ResolvedLanguage): AppStrings = when (lang) {
            ResolvedLanguage.ZH -> ZhStrings
            ResolvedLanguage.EN -> EnStrings
            ResolvedLanguage.JA -> JaStrings
        }

        val ALL: List<AppStrings> = listOf(ZhStrings, EnStrings, JaStrings)
    }
}

object ZhStrings : AppStrings {
override val language = ResolvedLanguage.ZH

    override val appName = "小诺画板"
    override val back = "返回"
    override val backArrow = "← 返回"
    override val close = "关闭"
    override val cancel = "取消"
    override val ok = "确定"
    override val delete = "删除"
    override val save = "保存"
    override val useLabel = "使用"
    override val show = "显示"
    override val hide = "隐藏"

    override val homeSubtitle = "选一张喜欢的画开始涂色吧"
    override val homeUpdateBadge = "新版"
    override val pagerPrev = "上一页"
    override val pagerNext = "下一页"
    override val pagerInfoTemplate = "第 %1\$d / %2\$d 页 · 共 %3\$d 张"
    override val badgeCompleted = "已完成"
    override val badgeDrawing = "画图"

    override val homeTabColoring = "涂色 / 画画"
    override val homeTabWriting = "练习写字"
    override val homeTabSettings = "设置"
    override val writingTitle = "写字练习"
    override val writingSubtitle = "选一张字卡，沿着空心字描一描吧"
    override val writingPackCardsTemplate = "%1\$s（%2\$d 张）"
    override val writingImportPack = "导入字帖包"
    override val writingImportPackOkTemplate = "✓ 已导入字帖包：%s"
    override val writingImportPackFailedTemplate = "导入字帖包失败：%s"
    override val writingFormatVector = "矢量图"
    override val writingFormatPng = "PNG 图"
    override val writingPracticedBadge = "已练"
    override val writingScoreBadgeTemplate = "%d 分"
    override val writingDemoBadge = "笔顺示范 · 先描一遍"
    override val writingRowUpperTemplate = "第 1 行 · 大写字母 %s"
    override val writingRowLowerTemplate = "第 2 行 · 小写字母 %s"
    override val writingRowComboTemplate = "第 3 行 · 大小写组合 %s + 自主临摹"
    override val writingRowPracticeMoreTemplate = "第 2 行 · 继续描红 %s"
    override val writingRowFreeSectionTemplate = "第 3 行 · 描红 %s + 自主临摹"
    override val writingRowGuidedHint = "前 2 个带引导 · 后 3 个空心描红"
    override val writingRowMidlineHint = "紧贴虚线与实线底线"
    override val writingRowFreeHint = "右侧留空，自己试着写"
    override val writingTryYourselfTemplate = "自己写 %s"
    override val writingGradeButton = "批改"
    override val writingGradeTitle = "自动批改结果"
    override val writingGradePointsTemplate = "%d 分"
    override val writingGradeNeatnessTemplate = "工整度（不出框）：%d%%"
    override val writingGradeCoverageTemplate = "完整度（描全笔画）：%d%%"
    override val writingGradeAttemptedTemplate = "已练字母：%1\$d / %2\$d 个"
    override val writingGradeFreeBonus = "✓ 自主临摹区也有练习，加分奖励！"
    override val writingGradeEmpty = "还没开始写哦，先沿着空心字母描几笔吧！"
    override val writingGradeFeedbackExcellent = "太棒啦！字写得又稳又工整，满分小能手！"
    override val writingGradeFeedbackGreat = "写得非常棒！笔画工整清晰，继续保持！"
    override val writingGradeFeedbackGoodMore = "已经写得很工整啦！再多描几个字母就能拿更高分！"
    override val writingGradeFeedbackStayInside = "写得很认真！慢一点沿着空心框里面写会更工整哦！"
    override val writingGradeFeedbackFullStrokes = "很稳很整齐！把每一笔都描完整就更棒啦！"
    override val writingGradeFeedbackKeepTrying = "加油！放慢速度沿着虚线一笔一画描，会越来越棒！"
    override val writingContinueBtn = "继续练习"
    override val writingPrevCard = "上一张"
    override val writingNextCard = "下一张"

    override val parentGateTitle = "家长验证"
    override val parentGatePromptTemplate = "请回答：%s"
    override val parentGateWrong = "答错啦，换一道题～"
    override val parentGateLongPress = "或 长按此处 2 秒"

    override val canvasLoadError = "这张画打不开了 😢"
    override val canvasLoading = "正在准备画纸…"
    override val canvasCelebration = "🎉 太棒啦！这幅画快涂完啦！"
    override val canvasNothingToUndo = "没有可以撤销的步骤啦"
    override val canvasExportingPng = "正在导出高清 PNG…"
    override val canvasExportSuccessTemplate = "✓ 已保存到相册 %s"
    override val exportFailedTemplate = "导出失败：%s"
    override val canvasConfirmReset = "确认清空?"
    override val canvasModeColoring = "涂色 ⇄"
    override val canvasModeDrawing = "画图 ⇄"
    override val cdSwitchCanvasMode = "切换涂色与画图模式"
    override val brushThin = "细"
    override val brushMedium = "中"
    override val brushThick = "粗"

    override val galleryDatePattern = "MM-dd HH:mm"
    override val galleryInProgressTemplate = "涂色中 %d%%"
    override val galleryStatusExported = " · 已导出相册"
    override val galleryStatusAutosaved = " · 自动保存"
    override val galleryContinue = "继续涂"
    override val galleryContinueDrawing = "继续画图"
    override val galleryFreshCopy = "新开重涂"
    override val galleryExportPng = "导出 PNG"
    override val galleryExporting = "导出中…"
    override val galleryMissingFile = "作品文件缺失"
    override val galleryExportedTemplate = "已导出：%s"
    override val galleryConfirmDelete = "确认删除?"

    override val aiNeedApiKey = "请先在 ⚙️ 家长设置 中填写 Gemini API Key"
    override val aiGenerateFailedTemplate = "生成失败：%s"
    override val aiSaveFailedTemplate = "保存失败：%s"
    override val aiGenerating = "⏳ 生成中…"
    override val aiPreviewLineArt = "涂色前 · 1-bit 线稿"
    override val aiPreviewRef = "涂色后 · 参考彩图"
    override val aiSaving = "⏳ 保存中…"
    override val aiSaveAndColor = "✓ 保存并立即开始涂色"
    override val aiSaveOnly = "仅保存"
    override val aiNoRef = "（无参考图）"
    override val promptDifficultyEasy = "幼儿大色块"
    override val promptDifficultyStandard = "进阶细线"

    override val homeCharacters = "数据管理"
    override val dataManageTitle = "数据管理"
    override val dataTabPicturesTemplate = "图片库（%d）"
    override val dataPicturesEmpty = "还没有已生成或导入的图片。"
    override val dataSourceAi = "AI"
    override val dataSourceImported = "导入"
    override val dataGeneratePicture = "AI 生成图片"
    override val dataPictureImportedTemplate = "✓ 已导入：%s"
    override val homeNewWorkTitle = "新建作品"
    override val homeNewWorkSubtitle = "选一张图片，或者让 AI 画一张"
    override val homeWorksTitleTemplate = "我的作品（%d）"
    override val charsTitleTemplate = "参考人物（%d）"
    override val charsAdd = "添加人物"
    override val charsEmpty = "还没有参考人物。点「添加人物」，选一张图片并起个名字。"
    override val charsNameTitle = "给人物起个名字"
    override val charsNamePlaceholder = "例如：艾莎"
    override val charsNameTaken = "这个名字已经用过了"
    override val charsNameBlank = "请输入名字"
    override val charsRename = "改名"
    override val charsImporting = "正在导入…"
    override val charsImportFailedTemplate = "导入失败：%s"
    override val charsImportedTemplate = "已导入 %d 个人物"
    override val charsPickerUnavailable = "无法打开文件选择器"
    override val pickTitle = "选择图片"
    override val pickFilterAll = "全部"
    override val pickGenerateTitle = "生成新图"
    override val pickGenerateSubtitle = "说一句话或打字，让 AI 画出来"
    override val pickImportTitle = "导入图片"
    override val pickImportSubtitle = "从相册或文件导入图片"
    override val pickEmptyFiltered = "这个人物还没有图片"
    override val genCharactersLabelTemplate = "画里的人物（最多 %d 个）"
    override val genManage = "管理人物"
    override val genNoCharacters = "还没有参考人物，也可以直接描述想画的内容。"
    override val genRequestLabel = "想画什么？"
    override val genTextPlaceholder = "例如：艾莎和安娜一起堆雪人"
    override val genTooManyCharactersTemplate = "最多选 %d 个人物"
    override val genNeedRequest = "请先说一句话、打字，或者选一个人物"
    override val genButton = "开始生成"
    override val genUnderstanding = "正在理解…"
    override val genNotUnderstood = "没听明白，请再说一次或打字"
    override val genHeardTemplate = "听到了：%s"
    override val genHeardCharactersTemplate = "（人物：%s）"
    override val genHeardHint = " 没问题就点「开始生成」"
    override val genDone = "画好了！"
    override val genFallbackNote = "（理解模型不可用，已按原文生成）"
    override val genSaved = "已保存，可以在「选择图片」里找到"
    override val voiceStart = "按一下说话"
    override val voiceStop = "说完了"
    override val voiceListening = "正在听…说完后再按一下"
    override val voiceRecognizing = "正在识别…"
    override val voicePermissionDenied = "需要麦克风权限才能语音输入"
    override val voiceMicFailed = "无法打开麦克风"
    override val voiceTooQuiet = "没有听到声音，请靠近一点再说一次"
    override val settingsUnderstandingModelLabel = "语音和文字理解模型"
    override val settingsUnderstandingModelDesc = "把语音或文字整理成画面描述；与生图共用 API Key 和 Base URL。"
    override val cdMic = "语音输入"

    override val aiStep1GenerateLine = "① 正在生成黑白封闭线稿…"
    override val aiStep2Sanitize = "② 本地二值化去噪 + 闭运算封口质检…"
    override val aiStep3Colorize = "③ 正在生成像素对齐的参考涂色图…"
    override val aiDecodeLineError = "无法解码模型返回的线稿图片"
    override val aiLineQcNoteTemplate = "线稿质检：%d 块可填色区域"
    override val aiRefFailedSuffixTemplate = "（参考图生成失败：%s）"
    override val aiImportNoteTemplate = "导入线稿：%d 块可填色区域"
    override val geminiDefaultSuffix = "（默认）"
    override val geminiNoImageReturnedTemplate = "模型未返回图片：%s"
    override val geminiMissingApiKeySettings = "请先在家长设置中填写 Gemini API Key"
    override val geminiMissingApiKeyShort = "请先填写 API Key"
    override val geminiNetworkFailedTemplate = "网络连接失败：%s"
    override val geminiParseFailed = "无法解析模型响应"
    override val geminiSafetyBlockedTemplate = "请求被安全策略拦截：%s"
    override val geminiMissingCandidates = "模型响应缺少 candidates"
    override val geminiCorruptImage = "模型返回的图片数据损坏"
    override val geminiEmptyImage = "模型返回的图片数据为空"
    override val geminiConnectSuccessTemplate = "连接成功 ✓ %s"
    override val geminiInvalidBaseUrlTemplate = "Base URL 格式错误（需以 https:// 开头）：%s"
    override val geminiInvalidApiKeyChars = "API Key 含有非法字符"
    override val geminiHttp400 = "请求参数错误"
    override val geminiHttp401_403 = "API Key 无效或无权限"
    override val geminiHttp404 = "模型不存在或 Base URL 错误"
    override val geminiHttp429 = "调用过于频繁或配额不足"
    override val geminiHttp5xx = "服务暂时不可用"
    override val geminiHttpOther = "请求失败"

    override val settingsTitle = "⚙️ 家长设置"
    override val settingsVersionEditionTemplate = "v%s · BOOX 优化版"
    override val settingsLanguageTitle = "界面语言"
    override val settingsLanguageDesc = "选择界面显示语言，切换后立即生效。"
    override val languageSystem = "跟随系统"
    override val settingsGeminiTitle = "Gemini AI 生图配置"
    override val settingsApiKeyLabel = "API Key（仅保存在本机）"
    override val settingsBaseUrlLabel = "自定义 Base URL 代理（选填）"
    override val settingsApiModeLabel = "接口模式"
    override val settingsApiModeGemini = "Gemini API (v1beta)"
    override val settingsApiModeVertex = "Vertex AI (v1)"
    override val settingsApiModeDesc = "与生图和语音理解共用 API Key 和 Base URL；Vertex AI 模式支持完整安全参数设置。"
    override val settingsModelLabel = "模型"
    override val settingsCustomModelPlaceholder = "自定义模型名，如 gemini-xxx-image"
    override val settingsSaved = "✓ 已保存"
    override val settingsTestConnectivity = "测试连通性"
    override val settingsTesting = "测试中…"
    override val settingsBooxCardTitle = "BOOX 墨水屏、交互与诊断"
    override val settingsOnyxDeviceTemplate = "Onyx 设备：%s"
    override val settingsBooxSdkModeTitle = "BOOX SDK 模式"
    override val settingsBooxSdkOff = "关闭 SDK（标准）"
    override val settingsBooxSdkEpdOnly = "仅墨水屏快刷"
    override val settingsBooxSdkFull = "完整（直绘）"
    override val settingsBooxSdkDesc = "「关闭 SDK」与未集成 SDK 时完全一致；「仅墨水屏快刷」实时显示真实颜色并保留不涂出线；「完整（直绘）」启用硬件手写层。"
    override val settingsBooxAutoDesc = "涂色模式关闭 SDK，画图模式自动启用 BOOX SDK 硬件直绘。"
    override val settingsRefreshModeTitle = "默认刷新模式"
    override val settingsRefreshRegalRec = "REGAL 清晰（推荐）"
    override val settingsSoundTitle = "涂色音效与完成夸奖"
    override val settingsSoundOff = "静音（默认）"
    override val settingsSoundOn = "轻柔音效"
    override val settingsPalmRejectionTitle = "防误触"
    override val settingsInputBoth = "👆 手笔皆可"
    override val settingsInputStylusOnly = "✍️ 仅笔作画"
    override val settingsStayInsideTitle = "不涂出线"
    override val settingsStayInsideOn = "🔒 不涂出线"
    override val settingsStayInsideOff = "🎨 自由涂鸦"
    override val settingsImportTitle = "本地导入"
    override val settingsImportDesc = "从相册 / 文件选择线稿图片，自动二值化、去噪并封口，加入「AI 魔法」图库。"
    override val settingsImportButton = "📂 从本地相册 / 文件导入"
    override val settingsImportBusy = "正在导入并转换为封闭线稿…"
    override val settingsImportDecodeError = "无法读取图片"
    override val settingsImportTitleTemplate = "导入 · %s"
    override val settingsImportFailedTemplate = "导入失败：%s"
    override val settingsDiagTitle = "诊断"
    override val settingsDiagDescTemplate = "记录笔迹延迟、刷新与 BOOX 手写层状态（最近 %1\$d 条，当前 %2\$d 条，不含画作内容）。遇到卡顿时先画几笔，再导出日志发给开发者。"
    override val settingsDiagExport = "导出诊断日志"
    override val settingsDiagExporting = "正在导出…"
    override val settingsDiagExportOkTemplate = "✓ 已保存 %1\$d 条日志到 %2\$s"
    override val settingsDiagExportFailedTemplate = "✗ 导出失败：%s"
    override val settingsDiagShare = "分享日志"
    override val settingsDiagShareOkTemplate = "已打开分享（%1\$d 条 · %2\$s）"
    override val settingsDiagShareLaunchFailedTemplate = "✗ 无法分享：%s"
    override val settingsDiagShareFailedTemplate = "✗ 分享失败：%s"
    override val diagCreateFileFailed = "无法创建下载文件"
    override val diagWriteFailed = "无法写入下载目录"
    override val diagShareChooserTitle = "分享诊断日志"
    override val galleryCreateFileFailed = "无法创建相册文件"
    override val galleryWriteFailed = "无法写入相册"

    override val feedbackCardTitle = "反馈给 Agent"
    override val feedbackSubtitleUnset = "设置 Agent 反馈邮箱后，可一键发送反馈与最近诊断日志。"
    override val feedbackSubtitleConfiguredTemplate = "接收邮箱：%s"
    override val feedbackOpenButton = "✉️ 发送反馈给 Agent"
    override val feedbackDialogTitle = "发送反馈给 Agent"
    override val feedbackSubjectPreviewTemplate = "邮件主题：%s"
    override val feedbackEmailLabel = "Agent 反馈邮箱（仅保存在本机）"
    override val feedbackEmailInvalid = "请输入有效的邮箱地址"
    override val feedbackEmailSaved = "✓ 反馈邮箱已保存"
    override val feedbackEmailCleared = "✓ 已清空反馈邮箱"
    override val feedbackSaveEmailButton = "保存邮箱"
    override val feedbackSummaryLabel = "标题（选填）"
    override val feedbackSummaryPlaceholder = "简要描述问题或需求"
    override val feedbackDetailsLabel = "问题描述"
    override val feedbackDetailsPlaceholder = "复现步骤或期望效果"
    override val feedbackContentRequired = "请至少填写标题、问题描述或增加一张图片"
    override val feedbackAddImage = "📷 增加图片（选填）"
    override val feedbackChangeImage = "📷 更换图片"
    override val feedbackRemoveImage = "移除"
    override val feedbackIncludeLogsTitle = "附带最近约 10 分钟诊断日志"
    override val feedbackIncludeLogsDesc = "自动附带脱敏后的运行日志与最近异常记录（不含画作与密钥）"
    override val feedbackToggleOn = "已开启"
    override val feedbackToggleOff = "已关闭"
    override val feedbackSendButton = "发送反馈"
    override val feedbackSending = "正在准备反馈…"
    override val feedbackChooserTitle = "选择邮件应用"
    override val feedbackNoEmailApp = "未找到可用的邮件应用"
    override val feedbackImageAttachFailed = "无法读取或附加所选图片"
    override val feedbackDefaultSummary = "问题反馈"
    override val feedbackImageOnlySummary = "图片反馈"

    override val einkModeNormal = "标准"
    override val einkModeRegal = "REGAL 清晰"
    override val einkModeFast = "快速"
    override val einkModeFull = "全刷"
    override val booxSdkModeOffShort = "关闭 SDK"
    override val booxSdkModeEpdOnlyShort = "仅快刷"
    override val booxSdkModeFullShort = "完整（直绘）"
    override val booxStatusNotBooxTemplate = "未检测到 BOOX 设备（%1\$s %2\$s）· 标准 Android 刷新模式"
    override val booxStatusSdkDisabledTemplate = "已检测到 BOOX %s · 已关闭 BOOX SDK（标准 Android 刷新模式）"
    override val booxStatusSdkFailedTemplate = "检测到 BOOX 设备，但 Onyx SDK 初始化失败（%s）· 已降级为标准刷新"
    override val booxStatusUninitialized = "未初始化"
    override val booxStatusEpdTouchHelperTemplate = "已检测到 BOOX %1\$s ✓ EPD 局部刷新 + TouchHelper 硬件直绘（%2\$s）"
    override val booxStatusEpdOnlyReason = "当前为「仅墨水屏快刷」模式"
    override val booxStatusNoStylusReason = "未检测到手写笔或非 arm64 设备"
    override val booxStatusEpdTemplate = "已检测到 BOOX %1\$s ✓ EPD 局部刷新 · 硬件直绘未启用（%2\$s）"
    override val booxTouchHelperMissedTemplate = "TouchHelper 连续 %d 笔未回传笔迹"

    override val otaTitle = "软件更新（GitHub OTA）"
    override val otaCurrentVersionTemplate = "当前 v%s"
    override val otaIdleDesc = "自动检测 GitHub Releases 新版本，支持 SHA-256 与签名校验后一键安装。"
    override val otaCheckButton = "🔄 检查更新"
    override val otaChecking = "正在连接 GitHub 检查新版本…"
    override val otaUpToDateTemplate = "✓ 已是最新版本（v%s）"
    override val otaRecheckButton = "🔄 重新检查"
    override val otaAvailableTemplate = "🎉 发现新版本：%1\$s%2\$s"
    override val otaDownloadInstallButton = "⬇️ 下载并安装"
    override val otaReleasePageButton = "🌐 发布页"
    override val otaDownloadingPctTemplate = "正在下载 %1\$s：%2\$d%%（%3\$s %4\$s%5\$s）"
    override val otaDownloadingNoPctTemplate = "正在下载 %1\$s：%2\$s %3\$s%4\$s"
    override val otaCancelDownloadButton = "取消下载"
    override val otaVerifying = "正在校验安装包完整性与签名…"
    override val otaReadyTemplate = "✓ %s 已下载并通过签名校验"
    override val otaInstallNowTemplate = "📦 立即安装 %s"
    override val otaRetryButton = "🔄 重试"
    override val otaInstallerLaunched = "已拉起系统安装器"
    override val otaUnknownSourcesHint = "请允许「安装未知应用」权限，返回后将自动安装"
    override val updateApkReadInstalledFailed = "无法读取已安装应用信息"
    override val updateApkParseFailed = "APK 解析失败，文件可能已损坏"
    override val updateApkPackageMismatchTemplate = "APK 包名不匹配 (%s)"
    override val updateApkDowngradeTemplate = "新包版本号 (%1\$d) 低于当前版本 (%2\$d)"
    override val updateApkSignatureMismatch = "APK 签名与当前安装版本不一致，已拦截安装"
    override val updateFoundNoAssetTemplate = "发现 %s，但暂未附带 APK 文件"
    override val updateCheckFailed = "检查更新失败"
    override val updateDownloadFailed = "下载失败"
    override val updateNoVerifiedApk = "还没有已校验的安装包"
    override val updateCachedApkCleared = "缓存的安装包已被清理，请重新检查更新"
    override val updateApkMissing = "安装包不存在，请重新下载"
    override val updateLaunchInstallerFailed = "无法拉起系统安装器"
    override val updateErrRateLimited = "GitHub 请求过于频繁，请稍后再试"
    override val updateErrVerifyFailed = "安装包签名或校验失败"
    override val updateErrInsecureUrl = "拦截了不安全的更新地址"
    override val updateErrTimeout = "连接 GitHub 超时，请检查网络"
    override val updateErrNotFound = "GitHub 暂未发布新版本"
    override val updateErrNoAsset = "新版本暂未附带 APK 文件"
    override val updateErrCorruptDownload = "安装包下载不完整或损坏"
    override val updateErrBadJson = "无法解析 GitHub 版本信息"
    override val updateErrCancelled = "已取消更新"
    override val updateErrNetwork = "无法连接 GitHub"
    override val updateErrCannotReachGithub = "无法连接 GitHub（请检查网络）"

    override val crayons = mapOf(
        "black" to "黑色",
        "dark_gray" to "深灰",
        "mid_gray" to "中灰",
        "light_gray" to "浅灰",
        "white" to "白色",
        "red" to "红色",
        "green" to "绿色",
        "navy_blue" to "海军蓝",
        "aqua" to "水蓝",
        "violet" to "亮紫",
        "orange" to "橙色",
        "lemon" to "柠檬黄",
        "dark_green" to "深绿",
        "purple" to "紫色",
        "sky_blue" to "天蓝",
        "orange_red" to "橙红",
    )

    override val cdBack = "返回"
    override val cdCrayon = "蜡笔"
    override val cdPaintBucket = "油漆桶"
    override val cdEraser = "橡皮"
    override val cdClipLocked = "已锁定不出线"
    override val cdClipUnlocked = "自由涂鸦"
    override val cdUndo = "撤销"
    override val cdClearGhosting = "清残影"
    override val cdSaveExport = "保存导出"
    override val cdResetCanvas = "重置画布"
    override val cdStylusOnly = "仅笔作画"
    override val cdFingerAndStylus = "手笔皆可"
    override val cdCollapseMoreColors = "收起更多颜色"
    override val cdExpandMoreColors = "展开更多颜色"
    override val cdShowRef = "显示参考图"
    override val cdRefImage = "参考涂色图"
    override val cdParentLock = "家长锁"
    override val cdParentSettings = "家长设置"
    override val cdNewVersion = "新版本"
    override val cdMyWorks = "我的作品"
    override val cdStar = "星星"
    override val cdPrevPage = "上一页"
    override val cdNextPage = "下一页"
    override val cdNewColoringPage = "生成新涂色页"
    override val cdBackspace = "删除"
}

object EnStrings : AppStrings {
override val language = ResolvedLanguage.EN

    override val appName = "XiaonuoBoard"
    override val back = "Back"
    override val backArrow = "← Back"
    override val close = "Close"
    override val cancel = "Cancel"
    override val ok = "OK"
    override val delete = "Delete"
    override val save = "Save"
    override val useLabel = "Use"
    override val show = "Show"
    override val hide = "Hide"

    override val homeSubtitle = "Pick a favorite picture to start coloring"
    override val homeUpdateBadge = "Update"
    override val pagerPrev = "Prev"
    override val pagerNext = "Next"
    override val pagerInfoTemplate = "Page %1\$d / %2\$d · %3\$d total"
    override val badgeCompleted = "Done"
    override val badgeDrawing = "Draw"

    override val homeTabColoring = "Color & Draw"
    override val homeTabWriting = "Writing"
    override val homeTabSettings = "Settings"
    override val writingTitle = "Writing Practice"
    override val writingSubtitle = "Pick a card and trace along the hollow letters"
    override val writingPackCardsTemplate = "%1\$s (%2\$d)"
    override val writingImportPack = "Import Pack"
    override val writingImportPackOkTemplate = "✓ Imported pack: %s"
    override val writingImportPackFailedTemplate = "Pack import failed: %s"
    override val writingFormatVector = "Vector"
    override val writingFormatPng = "PNG"
    override val writingPracticedBadge = "Done"
    override val writingScoreBadgeTemplate = "%d pts"
    override val writingDemoBadge = "Stroke Guide"
    override val writingRowUpperTemplate = "Row 1 · Uppercase %s"
    override val writingRowLowerTemplate = "Row 2 · Lowercase %s"
    override val writingRowComboTemplate = "Row 3 · %s Pairs + Free Practice"
    override val writingRowPracticeMoreTemplate = "Row 2 · Practice %s"
    override val writingRowFreeSectionTemplate = "Row 3 · %s + Free Practice"
    override val writingRowGuidedHint = "2 guided · 3 hollow"
    override val writingRowMidlineHint = "Between midline and baseline"
    override val writingRowFreeHint = "Try writing on the right"
    override val writingTryYourselfTemplate = "Write %s"
    override val writingGradeButton = "Grade"
    override val writingGradeTitle = "Handwriting Score"
    override val writingGradePointsTemplate = "%d pts"
    override val writingGradeNeatnessTemplate = "Neatness (inside lines): %d%%"
    override val writingGradeCoverageTemplate = "Completeness (full strokes): %d%%"
    override val writingGradeAttemptedTemplate = "Letters traced: %1\$d / %2\$d"
    override val writingGradeFreeBonus = "✓ Bonus points for freehand practice!"
    override val writingGradeEmpty = "Nothing written yet — trace a few hollow letters first!"
    override val writingGradeFeedbackExcellent = "Amazing! Super neat and steady handwriting!"
    override val writingGradeFeedbackGreat = "Great job! Clean strokes and awesome effort!"
    override val writingGradeFeedbackGoodMore = "Very neat so far! Trace a few more letters for an even higher score!"
    override val writingGradeFeedbackStayInside = "Nice try! Slow down a little and stay inside the hollow lines!"
    override val writingGradeFeedbackFullStrokes = "Super tidy! Make sure to trace every stroke all the way!"
    override val writingGradeFeedbackKeepTrying = "Keep going! Trace slowly along the dashed guide!"
    override val writingContinueBtn = "Keep Practicing"
    override val writingPrevCard = "Prev"
    override val writingNextCard = "Next"

    override val parentGateTitle = "Parent Verification"
    override val parentGatePromptTemplate = "Answer: %s"
    override val parentGateWrong = "Wrong answer, try a new one"
    override val parentGateLongPress = "Or press & hold here for 2s"

    override val canvasLoadError = "Could not open this page 😢"
    override val canvasLoading = "Preparing paper…"
    override val canvasCelebration = "🎉 Awesome! Almost finished!"
    override val canvasNothingToUndo = "Nothing to undo"
    override val canvasExportingPng = "Exporting HD PNG…"
    override val canvasExportSuccessTemplate = "✓ Saved to Gallery %s"
    override val exportFailedTemplate = "Export failed: %s"
    override val canvasConfirmReset = "Clear all?"
    override val canvasModeColoring = "Color ⇄"
    override val canvasModeDrawing = "Draw ⇄"
    override val cdSwitchCanvasMode = "Switch coloring and drawing mode"
    override val brushThin = "Thin"
    override val brushMedium = "Medium"
    override val brushThick = "Thick"

    override val galleryDatePattern = "MMM d HH:mm"
    override val galleryInProgressTemplate = "Coloring %d%%"
    override val galleryStatusExported = " · Exported"
    override val galleryStatusAutosaved = " · Auto-saved"
    override val galleryContinue = "Continue"
    override val galleryContinueDrawing = "Draw"
    override val galleryFreshCopy = "Start Fresh"
    override val galleryExportPng = "Export PNG"
    override val galleryExporting = "Exporting…"
    override val galleryMissingFile = "Artwork file missing"
    override val galleryExportedTemplate = "Exported: %s"
    override val galleryConfirmDelete = "Confirm?"

    override val aiNeedApiKey = "Please set your Gemini API Key in ⚙️ Parent Settings first"
    override val aiGenerateFailedTemplate = "Generation failed: %s"
    override val aiSaveFailedTemplate = "Save failed: %s"
    override val aiGenerating = "⏳ Generating…"
    override val aiPreviewLineArt = "Before · 1-bit Line Art"
    override val aiPreviewRef = "After · Colored Reference"
    override val aiSaving = "⏳ Saving…"
    override val aiSaveAndColor = "✓ Save & Color Now"
    override val aiSaveOnly = "Save Only"
    override val aiNoRef = "(No reference)"
    override val promptDifficultyEasy = "Large Regions"
    override val promptDifficultyStandard = "Detailed Lines"

    override val homeCharacters = "Data"
    override val dataManageTitle = "Data Management"
    override val dataTabPicturesTemplate = "Pictures (%d)"
    override val dataPicturesEmpty = "No generated or imported pictures yet."
    override val dataSourceAi = "AI"
    override val dataSourceImported = "Import"
    override val dataGeneratePicture = "AI Generate"
    override val dataPictureImportedTemplate = "✓ Imported: %s"
    override val homeNewWorkTitle = "New Artwork"
    override val homeNewWorkSubtitle = "Pick a picture or let AI draw one"
    override val homeWorksTitleTemplate = "My Artworks (%d)"
    override val charsTitleTemplate = "Characters (%d)"
    override val charsAdd = "Add Character"
    override val charsEmpty = "No characters yet. Tap Add Character, pick a picture and give it a name."
    override val charsNameTitle = "Name this character"
    override val charsNamePlaceholder = "e.g., Elsa"
    override val charsNameTaken = "That name is already used"
    override val charsNameBlank = "Please enter a name"
    override val charsRename = "Rename"
    override val charsImporting = "Importing…"
    override val charsImportFailedTemplate = "Import failed: %s"
    override val charsImportedTemplate = "Imported %d character(s)"
    override val charsPickerUnavailable = "Could not open the file picker"
    override val pickTitle = "Choose a Picture"
    override val pickFilterAll = "All"
    override val pickGenerateTitle = "Make a New Picture"
    override val pickGenerateSubtitle = "Say it or type it and let AI draw"
    override val pickImportTitle = "Import Image"
    override val pickImportSubtitle = "Pick a picture from gallery or files"
    override val pickEmptyFiltered = "No pictures with this character yet"
    override val genCharactersLabelTemplate = "Characters in the picture (up to %d)"
    override val genManage = "Manage"
    override val genNoCharacters = "No characters yet. You can still just describe a picture."
    override val genRequestLabel = "What should we draw?"
    override val genTextPlaceholder = "e.g., Elsa and Anna building a snowman"
    override val genTooManyCharactersTemplate = "Pick up to %d characters"
    override val genNeedRequest = "Say something, type, or pick a character first"
    override val genButton = "Generate"
    override val genUnderstanding = "Understanding…"
    override val genNotUnderstood = "Didn't catch that. Please try again or type."
    override val genHeardTemplate = "Heard: %s"
    override val genHeardCharactersTemplate = " (characters: %s)"
    override val genHeardHint = " Tap Generate if it looks right."
    override val genDone = "Done!"
    override val genFallbackNote = " (understanding model unavailable; used the text as is)"
    override val genSaved = "Saved. Find it under Choose a Picture."
    override val voiceStart = "Tap to Speak"
    override val voiceStop = "Done"
    override val voiceListening = "Listening… tap again when you are done"
    override val voiceRecognizing = "Recognizing…"
    override val voicePermissionDenied = "Microphone permission is needed for voice input"
    override val voiceMicFailed = "Could not open the microphone"
    override val voiceTooQuiet = "Didn't hear anything. Move closer and try again."
    override val settingsUnderstandingModelLabel = "Speech & Text Understanding Model"
    override val settingsUnderstandingModelDesc = "Turns speech or text into a picture description; shares the API key and base URL with image generation."
    override val cdMic = "Voice input"

    override val aiStep1GenerateLine = "① Generating closed black-and-white line art…"
    override val aiStep2Sanitize = "② Local binarization, despeckling & gap-closing QC…"
    override val aiStep3Colorize = "③ Generating pixel-aligned colored reference…"
    override val aiDecodeLineError = "Failed to decode line art image returned by model"
    override val aiLineQcNoteTemplate = "Line QC: %d fillable regions"
    override val aiRefFailedSuffixTemplate = " (reference failed: %s)"
    override val aiImportNoteTemplate = "Imported line art: %d fillable regions"
    override val geminiDefaultSuffix = " (Default)"
    override val geminiNoImageReturnedTemplate = "Model returned no image: %s"
    override val geminiMissingApiKeySettings = "Please enter your Gemini API Key in Parent Settings first"
    override val geminiMissingApiKeyShort = "Please enter an API Key first"
    override val geminiNetworkFailedTemplate = "Network error: %s"
    override val geminiParseFailed = "Failed to parse model response"
    override val geminiSafetyBlockedTemplate = "Request blocked by safety policy: %s"
    override val geminiMissingCandidates = "Model response missing candidates"
    override val geminiCorruptImage = "Corrupted image data returned by model"
    override val geminiEmptyImage = "Empty image data returned by model"
    override val geminiConnectSuccessTemplate = "Connected ✓ %s"
    override val geminiInvalidBaseUrlTemplate = "Invalid Base URL (must start with https://): %s"
    override val geminiInvalidApiKeyChars = "API Key contains invalid characters"
    override val geminiHttp400 = "Bad request"
    override val geminiHttp401_403 = "Invalid or unauthorized API Key"
    override val geminiHttp404 = "Model not found or invalid Base URL"
    override val geminiHttp429 = "Rate limited or quota exceeded"
    override val geminiHttp5xx = "Service temporarily unavailable"
    override val geminiHttpOther = "Request failed"

    override val settingsTitle = "⚙️ Parent Settings"
    override val settingsVersionEditionTemplate = "v%s · BOOX Edition"
    override val settingsLanguageTitle = "Language"
    override val settingsLanguageDesc = "Choose the app display language. Changes apply immediately."
    override val languageSystem = "System Default"
    override val settingsGeminiTitle = "Gemini AI Image Generation"
    override val settingsApiKeyLabel = "API Key (stored locally only)"
    override val settingsBaseUrlLabel = "Custom Base URL Proxy (optional)"
    override val settingsApiModeLabel = "API Endpoint"
    override val settingsApiModeGemini = "Gemini API (v1beta)"
    override val settingsApiModeVertex = "Vertex AI (v1)"
    override val settingsApiModeDesc = "Shares API Key and Base URL across image and voice models; Vertex AI mode enables full safety parameters."
    override val settingsModelLabel = "Model"
    override val settingsCustomModelPlaceholder = "Custom model ID, e.g. gemini-xxx-image"
    override val settingsSaved = "✓ Saved"
    override val settingsTestConnectivity = "Test Connection"
    override val settingsTesting = "Testing…"
    override val settingsBooxCardTitle = "BOOX E-Ink, Input & Diagnostics"
    override val settingsOnyxDeviceTemplate = "Onyx device: %s"
    override val settingsBooxSdkModeTitle = "BOOX SDK Mode"
    override val settingsBooxSdkOff = "SDK Off (Standard)"
    override val settingsBooxSdkEpdOnly = "EPD Fast Refresh"
    override val settingsBooxSdkFull = "Full (Raw Pen)"
    override val settingsBooxSdkDesc = "\"SDK Off\" uses standard Android drawing; \"EPD Fast Refresh\" keeps real colors and stay-inside-lines clipping; \"Full (Raw Pen)\" enables the hardware pen overlay."
    override val settingsBooxAutoDesc = "SDK is off in Coloring mode and automatically enabled for low-latency pen drawing in Drawing mode."
    override val settingsRefreshModeTitle = "Default Refresh Mode"
    override val settingsRefreshRegalRec = "REGAL Crisp (Rec.)"
    override val settingsSoundTitle = "Coloring & Celebration Sounds"
    override val settingsSoundOff = "Silent (Default)"
    override val settingsSoundOn = "Gentle Sounds"
    override val settingsPalmRejectionTitle = "Palm Rejection"
    override val settingsInputBoth = "👆 Finger & Stylus"
    override val settingsInputStylusOnly = "✍️ Stylus Only"
    override val settingsStayInsideTitle = "Stay Inside Lines"
    override val settingsStayInsideOn = "🔒 Stay Inside"
    override val settingsStayInsideOff = "🎨 Free Coloring"
    override val settingsImportTitle = "Local Import"
    override val settingsImportDesc = "Pick a line-art image from gallery or files to binarize, clean, close gaps, and add to AI Magic."
    override val settingsImportButton = "📂 Import from Gallery / Files"
    override val settingsImportBusy = "Importing and converting to closed line art…"
    override val settingsImportDecodeError = "Unable to read image"
    override val settingsImportTitleTemplate = "Imported · %s"
    override val settingsImportFailedTemplate = "Import failed: %s"
    override val settingsDiagTitle = "Diagnostics"
    override val settingsDiagDescTemplate = "Records pen latency, refreshes, and BOOX pen layer state (last %1\$d entries, %2\$d buffered, no artwork content). Draw a few strokes when lag occurs, then export."
    override val settingsDiagExport = "Export Diag Log"
    override val settingsDiagExporting = "Exporting…"
    override val settingsDiagExportOkTemplate = "✓ Saved %1\$d entries to %2\$s"
    override val settingsDiagExportFailedTemplate = "✗ Export failed: %s"
    override val settingsDiagShare = "Share Log"
    override val settingsDiagShareOkTemplate = "Share opened (%1\$d entries · %2\$s)"
    override val settingsDiagShareLaunchFailedTemplate = "✗ Could not share: %s"
    override val settingsDiagShareFailedTemplate = "✗ Share failed: %s"
    override val diagCreateFileFailed = "Unable to create download file"
    override val diagWriteFailed = "Unable to write to Downloads folder"
    override val diagShareChooserTitle = "Share diagnostic log"
    override val galleryCreateFileFailed = "Unable to create gallery image file"
    override val galleryWriteFailed = "Unable to write to gallery"

    override val feedbackCardTitle = "Agent Feedback"
    override val feedbackSubtitleUnset = "Set your Agent feedback email to send feedback and recent diagnostic logs in one tap."
    override val feedbackSubtitleConfiguredTemplate = "Recipient: %s"
    override val feedbackOpenButton = "✉️ Send Feedback"
    override val feedbackDialogTitle = "Send Feedback to Agent"
    override val feedbackSubjectPreviewTemplate = "Subject: %s"
    override val feedbackEmailLabel = "Agent Feedback Email (stored locally only)"
    override val feedbackEmailInvalid = "Please enter a valid email address"
    override val feedbackEmailSaved = "✓ Feedback email saved"
    override val feedbackEmailCleared = "✓ Feedback email cleared"
    override val feedbackSaveEmailButton = "Save Email"
    override val feedbackSummaryLabel = "Title (optional)"
    override val feedbackSummaryPlaceholder = "Brief summary of issue or request"
    override val feedbackDetailsLabel = "Details"
    override val feedbackDetailsPlaceholder = "Steps to reproduce or expected behavior"
    override val feedbackContentRequired = "Please enter a title, details, or add an image"
    override val feedbackAddImage = "📷 Add Image (optional)"
    override val feedbackChangeImage = "📷 Change Image"
    override val feedbackRemoveImage = "Remove"
    override val feedbackIncludeLogsTitle = "Attach recent ~10 min diagnostic logs"
    override val feedbackIncludeLogsDesc = "Includes redacted runtime logs and recent crash info (no artwork or API keys)"
    override val feedbackToggleOn = "ON"
    override val feedbackToggleOff = "OFF"
    override val feedbackSendButton = "Send Feedback"
    override val feedbackSending = "Preparing feedback…"
    override val feedbackChooserTitle = "Choose email app"
    override val feedbackNoEmailApp = "No email app found on this device"
    override val feedbackImageAttachFailed = "Unable to read or attach the selected image"
    override val feedbackDefaultSummary = "Feedback"
    override val feedbackImageOnlySummary = "Screenshot feedback"

    override val einkModeNormal = "Normal"
    override val einkModeRegal = "REGAL Crisp"
    override val einkModeFast = "Fast"
    override val einkModeFull = "Full"
    override val booxSdkModeOffShort = "SDK Off"
    override val booxSdkModeEpdOnlyShort = "EPD Only"
    override val booxSdkModeFullShort = "Full (Raw)"
    override val booxStatusNotBooxTemplate = "No BOOX device detected (%1\$s %2\$s) · Standard Android refresh"
    override val booxStatusSdkDisabledTemplate = "BOOX %s detected · BOOX SDK disabled (Standard Android refresh)"
    override val booxStatusSdkFailedTemplate = "BOOX device detected, but Onyx SDK init failed (%s) · Standard refresh fallback"
    override val booxStatusUninitialized = "not initialized"
    override val booxStatusEpdTouchHelperTemplate = "BOOX %1\$s detected ✓ EPD partial refresh + TouchHelper raw pen (%2\$s)"
    override val booxStatusEpdOnlyReason = "EPD Fast Refresh mode"
    override val booxStatusNoStylusReason = "no stylus or non-arm64 device"
    override val booxStatusEpdTemplate = "BOOX %1\$s detected ✓ EPD partial refresh · Raw pen off (%2\$s)"
    override val booxTouchHelperMissedTemplate = "TouchHelper missed %d consecutive pen strokes"

    override val otaTitle = "Software Update (GitHub OTA)"
    override val otaCurrentVersionTemplate = "Current v%s"
    override val otaIdleDesc = "Automatically checks GitHub Releases with SHA-256 and signature verification for one-tap updates."
    override val otaCheckButton = "🔄 Check for Updates"
    override val otaChecking = "Connecting to GitHub to check for updates…"
    override val otaUpToDateTemplate = "✓ Up to date (v%s)"
    override val otaRecheckButton = "🔄 Check Again"
    override val otaAvailableTemplate = "🎉 Update available: %1\$s%2\$s"
    override val otaDownloadInstallButton = "⬇️ Download & Install"
    override val otaReleasePageButton = "🌐 Release"
    override val otaDownloadingPctTemplate = "Downloading %1\$s: %2\$d%% (%3\$s %4\$s%5\$s)"
    override val otaDownloadingNoPctTemplate = "Downloading %1\$s: %2\$s %3\$s%4\$s"
    override val otaCancelDownloadButton = "Cancel Download"
    override val otaVerifying = "Verifying package integrity and signature…"
    override val otaReadyTemplate = "✓ %s downloaded and signature verified"
    override val otaInstallNowTemplate = "📦 Install %s Now"
    override val otaRetryButton = "🔄 Retry"
    override val otaInstallerLaunched = "System installer launched"
    override val otaUnknownSourcesHint = "Please allow \"Install unknown apps\" permission; install will resume on return"
    override val updateApkReadInstalledFailed = "Unable to read installed app info"
    override val updateApkParseFailed = "Failed to parse APK; file may be corrupted"
    override val updateApkPackageMismatchTemplate = "APK package name mismatch (%s)"
    override val updateApkDowngradeTemplate = "New versionCode (%1\$d) is lower than installed (%2\$d)"
    override val updateApkSignatureMismatch = "APK signature does not match installed app; installation blocked"
    override val updateFoundNoAssetTemplate = "Found %s, but no APK asset is attached yet"
    override val updateCheckFailed = "Update check failed"
    override val updateDownloadFailed = "Download failed"
    override val updateNoVerifiedApk = "No verified installer package ready"
    override val updateCachedApkCleared = "Cached installer package was cleared; please check again"
    override val updateApkMissing = "Installer package missing; please download again"
    override val updateLaunchInstallerFailed = "Unable to launch system installer"
    override val updateErrRateLimited = "GitHub API rate limit reached; please try again later"
    override val updateErrVerifyFailed = "Package signature or checksum verification failed"
    override val updateErrInsecureUrl = "Blocked insecure update URL"
    override val updateErrTimeout = "Connection to GitHub timed out; please check your network"
    override val updateErrNotFound = "No release published on GitHub yet"
    override val updateErrNoAsset = "No APK asset attached to this release yet"
    override val updateErrCorruptDownload = "Downloaded package is incomplete or corrupted"
    override val updateErrBadJson = "Unable to parse GitHub release metadata"
    override val updateErrCancelled = "Update cancelled"
    override val updateErrNetwork = "Unable to connect to GitHub"
    override val updateErrCannotReachGithub = "Unable to reach GitHub (please check network)"

    override val crayons = mapOf(
        "black" to "Black",
        "dark_gray" to "Dark Gray",
        "mid_gray" to "Gray",
        "light_gray" to "Light Gray",
        "white" to "White",
        "red" to "Red",
        "green" to "Green",
        "navy_blue" to "Navy Blue",
        "aqua" to "Aqua",
        "violet" to "Violet",
        "orange" to "Orange",
        "lemon" to "Lemon Yellow",
        "dark_green" to "Dark Green",
        "purple" to "Purple",
        "sky_blue" to "Sky Blue",
        "orange_red" to "Orange Red",
    )

    override val cdBack = "Back"
    override val cdCrayon = "Crayon"
    override val cdPaintBucket = "Paint Bucket"
    override val cdEraser = "Eraser"
    override val cdClipLocked = "Stay inside lines locked"
    override val cdClipUnlocked = "Free coloring"
    override val cdUndo = "Undo"
    override val cdClearGhosting = "Clear ghosting"
    override val cdSaveExport = "Save & export"
    override val cdResetCanvas = "Reset canvas"
    override val cdStylusOnly = "Stylus only"
    override val cdFingerAndStylus = "Finger and stylus"
    override val cdCollapseMoreColors = "Hide more colors"
    override val cdExpandMoreColors = "Show more colors"
    override val cdShowRef = "Show reference"
    override val cdRefImage = "Reference coloring image"
    override val cdParentLock = "Parent lock"
    override val cdParentSettings = "Parent settings"
    override val cdNewVersion = "New version"
    override val cdMyWorks = "My Works"
    override val cdStar = "Star"
    override val cdPrevPage = "Previous page"
    override val cdNextPage = "Next page"
    override val cdNewColoringPage = "New coloring page"
    override val cdBackspace = "Backspace"
}

object JaStrings : AppStrings {
override val language = ResolvedLanguage.JA

    override val appName = "シャオヌオお絵かき"
    override val back = "戻る"
    override val backArrow = "← 戻る"
    override val close = "閉じる"
    override val cancel = "キャンセル"
    override val ok = "決定"
    override val delete = "削除"
    override val save = "保存"
    override val useLabel = "適用"
    override val show = "表示"
    override val hide = "隠す"

    override val homeSubtitle = "すきなぬりえをえらんであそぼう"
    override val homeUpdateBadge = "更新"
    override val pagerPrev = "まえへ"
    override val pagerNext = "つぎへ"
    override val pagerInfoTemplate = "%1\$d / %2\$d ページ · 全 %3\$d 枚"
    override val badgeCompleted = "かんせい"
    override val badgeDrawing = "お絵かき"

    override val homeTabColoring = "ぬりえ・お絵かき"
    override val homeTabWriting = "もじ練習"
    override val homeTabSettings = "設定"
    override val writingTitle = "もじ練習"
    override val writingSubtitle = "カードをえらんで、中ぬき文字をなぞってみよう"
    override val writingPackCardsTemplate = "%1\$s（%2\$d 枚）"
    override val writingImportPack = "パックを取込"
    override val writingImportPackOkTemplate = "✓ パックを取り込みました：%s"
    override val writingImportPackFailedTemplate = "パックの取り込み失敗：%s"
    override val writingFormatVector = "ベクター"
    override val writingFormatPng = "PNG 画像"
    override val writingPracticedBadge = "練習済"
    override val writingScoreBadgeTemplate = "%d 点"
    override val writingDemoBadge = "書き順のお手本"
    override val writingRowUpperTemplate = "1 行目 · 大文字 %s"
    override val writingRowLowerTemplate = "2 行目 · 小文字 %s"
    override val writingRowComboTemplate = "3 行目 · %s の組み合わせ＋自由練習"
    override val writingRowPracticeMoreTemplate = "2 行目 · なぞり練習 %s"
    override val writingRowFreeSectionTemplate = "3 行目 · %s ＋自由練習"
    override val writingRowGuidedHint = "ガイド付き 2 文字・中ぬき 3 文字"
    override val writingRowMidlineHint = "点線と下の線のあいだに書こう"
    override val writingRowFreeHint = "右がわに自分で書いてみよう"
    override val writingTryYourselfTemplate = "自分で %s"
    override val writingGradeButton = "採点"
    override val writingGradeTitle = "自動採点の結果"
    override val writingGradePointsTemplate = "%d 点"
    override val writingGradeNeatnessTemplate = "ていねいさ（はみ出さない）：%d%%"
    override val writingGradeCoverageTemplate = "しっかり度（線をなぞれた）：%d%%"
    override val writingGradeAttemptedTemplate = "なぞった文字：%1\$d / %2\$d 文字"
    override val writingGradeFreeBonus = "✓ 自由練習のボーナス点をゲット！"
    override val writingGradeEmpty = "まだ書かれていません。中ぬき文字をなぞってから採点してね！"
    override val writingGradeFeedbackExcellent = "すばらしい！とてもきれいで上手に書けたね！"
    override val writingGradeFeedbackGreat = "よくできました！せんがはっきりしていて上手だよ！"
    override val writingGradeFeedbackGoodMore = "とてもきれい！あと何文字かなぞるともっと高得点だよ！"
    override val writingGradeFeedbackStayInside = "よくがんばったね！ゆっくりわくの中をなぞるとなお良いよ！"
    override val writingGradeFeedbackFullStrokes = "とてもていねい！全部のせんをさいごまでなぞってみよう！"
    override val writingGradeFeedbackKeepTrying = "そのちょうし！点線にそってゆっくり書いてみよう！"
    override val writingContinueBtn = "つづけて練習"
    override val writingPrevCard = "まえの文字"
    override val writingNextCard = "つぎの文字"

    override val parentGateTitle = "保護者確認"
    override val parentGatePromptTemplate = "こたえてね：%s"
    override val parentGateWrong = "ちがうよ、べつのもんだいにチャレンジ！"
    override val parentGateLongPress = "または ここを 2 秒間長押し"

    override val canvasLoadError = "この絵を開けませんでした 😢"
    override val canvasLoading = "画用紙をじゅんび中…"
    override val canvasCelebration = "🎉 すごい！もうすぐかんせいだよ！"
    override val canvasNothingToUndo = "もどせる操作がありません"
    override val canvasExportingPng = "高画質 PNG を書き出し中…"
    override val canvasExportSuccessTemplate = "✓ ギャラリーに保存しました %s"
    override val exportFailedTemplate = "書き出し失敗：%s"
    override val canvasConfirmReset = "全部けす？"
    override val canvasModeColoring = "ぬりえ ⇄"
    override val canvasModeDrawing = "お絵かき ⇄"
    override val cdSwitchCanvasMode = "ぬりえとお絵かきモードを切替"
    override val brushThin = "細"
    override val brushMedium = "中"
    override val brushThick = "太"

    override val galleryDatePattern = "MM/dd HH:mm"
    override val galleryInProgressTemplate = "ぬり中 %d%%"
    override val galleryStatusExported = " · 書き出し済"
    override val galleryStatusAutosaved = " · 自動保存"
    override val galleryContinue = "つづきから"
    override val galleryContinueDrawing = "続けて描く"
    override val galleryFreshCopy = "新しくぬる"
    override val galleryExportPng = "PNG 書出"
    override val galleryExporting = "書き出し中…"
    override val galleryMissingFile = "作品ファイルが見つかりません"
    override val galleryExportedTemplate = "書き出し完了：%s"
    override val galleryConfirmDelete = "削除する？"

    override val aiNeedApiKey = "先に ⚙️ 保護者設定 で Gemini API Key を設定してください"
    override val aiGenerateFailedTemplate = "生成に失敗しました：%s"
    override val aiSaveFailedTemplate = "保存に失敗しました：%s"
    override val aiGenerating = "⏳ 生成中…"
    override val aiPreviewLineArt = "ぬる前 · 1-bit 線画"
    override val aiPreviewRef = "ぬった後 · カラー見本"
    override val aiSaving = "⏳ 保存中…"
    override val aiSaveAndColor = "✓ 保存してすぐぬる"
    override val aiSaveOnly = "保存のみ"
    override val aiNoRef = "（見本なし）"
    override val promptDifficultyEasy = "大きめパーツ"
    override val promptDifficultyStandard = "こまかめ線画"

    override val homeCharacters = "データ管理"
    override val dataManageTitle = "データ管理"
    override val dataTabPicturesTemplate = "画像（%d）"
    override val dataPicturesEmpty = "生成または取り込んだ画像はまだありません。"
    override val dataSourceAi = "AI"
    override val dataSourceImported = "取込"
    override val dataGeneratePicture = "AI 画像生成"
    override val dataPictureImportedTemplate = "✓ 取り込みました：%s"
    override val homeNewWorkTitle = "新しい作品"
    override val homeNewWorkSubtitle = "絵をえらぶか AI に描いてもらう"
    override val homeWorksTitleTemplate = "わたしの作品（%d）"
    override val charsTitleTemplate = "キャラクター（%d）"
    override val charsAdd = "キャラクターを追加"
    override val charsEmpty = "キャラクターはまだありません。「キャラクターを追加」で画像を選び、名前を付けてください。"
    override val charsNameTitle = "キャラクターの名前"
    override val charsNamePlaceholder = "例：エルサ"
    override val charsNameTaken = "その名前はすでに使われています"
    override val charsNameBlank = "名前を入力してください"
    override val charsRename = "名前を変更"
    override val charsImporting = "取り込み中…"
    override val charsImportFailedTemplate = "取り込みに失敗しました：%s"
    override val charsImportedTemplate = "%d 件のキャラクターを取り込みました"
    override val charsPickerUnavailable = "ファイル選択を開けませんでした"
    override val pickTitle = "絵をえらぶ"
    override val pickFilterAll = "すべて"
    override val pickGenerateTitle = "新しい絵を作る"
    override val pickGenerateSubtitle = "話すか入力して AI に描いてもらう"
    override val pickImportTitle = "画像を取り込む"
    override val pickImportSubtitle = "ギャラリーやファイルから取り込む"
    override val pickEmptyFiltered = "このキャラクターの絵はまだありません"
    override val genCharactersLabelTemplate = "絵に出すキャラクター（%d 人まで）"
    override val genManage = "キャラクター管理"
    override val genNoCharacters = "キャラクターはまだありません。描きたい内容だけでも作れます。"
    override val genRequestLabel = "何を描く？"
    override val genTextPlaceholder = "例：エルサとアナが雪だるまを作る"
    override val genTooManyCharactersTemplate = "キャラクターは %d 人までです"
    override val genNeedRequest = "話すか入力するか、キャラクターを選んでください"
    override val genButton = "生成する"
    override val genUnderstanding = "内容を理解中…"
    override val genNotUnderstood = "聞き取れませんでした。もう一度話すか入力してください"
    override val genHeardTemplate = "聞き取り：%s"
    override val genHeardCharactersTemplate = "（キャラクター：%s）"
    override val genHeardHint = " よければ「生成する」をタップ"
    override val genDone = "できました！"
    override val genFallbackNote = "（理解モデルが使えないため、入力のまま生成しました）"
    override val genSaved = "保存しました。「絵をえらぶ」から開けます"
    override val voiceStart = "タップして話す"
    override val voiceStop = "話し終わった"
    override val voiceListening = "聞いています…終わったらもう一度タップ"
    override val voiceRecognizing = "認識中…"
    override val voicePermissionDenied = "音声入力にはマイクの許可が必要です"
    override val voiceMicFailed = "マイクを開けませんでした"
    override val voiceTooQuiet = "声が聞こえませんでした。近づいてもう一度話してください"
    override val settingsUnderstandingModelLabel = "音声・文章の理解モデル"
    override val settingsUnderstandingModelDesc = "音声や文章を絵の説明に整えます。画像生成と同じ API Key と Base URL を使います。"
    override val cdMic = "音声入力"

    override val aiStep1GenerateLine = "① 白黒の閉じた線画を生成しています…"
    override val aiStep2Sanitize = "② ローカル二値化・ノイズ除去・線閉じ検査中…"
    override val aiStep3Colorize = "③ ピクセル一致のカラー見本を生成しています…"
    override val aiDecodeLineError = "モデルが返した線画画像をデコードできませんでした"
    override val aiLineQcNoteTemplate = "線画検査：塗り分け可能 %d 領域"
    override val aiRefFailedSuffixTemplate = "（見本生成失敗：%s）"
    override val aiImportNoteTemplate = "インポート線画：塗り分け可能 %d 領域"
    override val geminiDefaultSuffix = "（デフォルト）"
    override val geminiNoImageReturnedTemplate = "モデルから画像が返されませんでした：%s"
    override val geminiMissingApiKeySettings = "先に保護者設定で Gemini API Key を入力してください"
    override val geminiMissingApiKeyShort = "先に API Key を入力してください"
    override val geminiNetworkFailedTemplate = "ネットワークエラー：%s"
    override val geminiParseFailed = "モデルの応答を解析できませんでした"
    override val geminiSafetyBlockedTemplate = "安全ポリシーによりブロックされました：%s"
    override val geminiMissingCandidates = "モデル応答に candidates がありません"
    override val geminiCorruptImage = "モデルの画像データが破損しています"
    override val geminiEmptyImage = "モデルの画像データが空です"
    override val geminiConnectSuccessTemplate = "接続成功 ✓ %s"
    override val geminiInvalidBaseUrlTemplate = "Base URL の形式が正しくありません（https:// で開始）：%s"
    override val geminiInvalidApiKeyChars = "API Key に無効な文字が含まれています"
    override val geminiHttp400 = "リクエストパラメータ不正"
    override val geminiHttp401_403 = "API Key が無効または権限不足です"
    override val geminiHttp404 = "モデルが存在しないか Base URL が誤っています"
    override val geminiHttp429 = "リクエスト過多またはクォータ不足です"
    override val geminiHttp5xx = "サービスが一時的に利用できません"
    override val geminiHttpOther = "リクエストに失敗しました"

    override val settingsTitle = "⚙️ 保護者設定"
    override val settingsVersionEditionTemplate = "v%s · BOOX 最適化版"
    override val settingsLanguageTitle = "表示言語"
    override val settingsLanguageDesc = "アプリの表示言語を選択します。変更はすぐに反映されます。"
    override val languageSystem = "システムに従う"
    override val settingsGeminiTitle = "Gemini AI 画像生成設定"
    override val settingsApiKeyLabel = "API Key（端末内のみに保存）"
    override val settingsBaseUrlLabel = "カスタム Base URL プロキシ（任意）"
    override val settingsApiModeLabel = "API エンドポイント"
    override val settingsApiModeGemini = "Gemini API (v1beta)"
    override val settingsApiModeVertex = "Vertex AI (v1)"
    override val settingsApiModeDesc = "画像生成と音声理解で API Key と Base URL を共有します。Vertex AI モードでは完全な安全パラメータを使用します。"
    override val settingsModelLabel = "モデル"
    override val settingsCustomModelPlaceholder = "カスタムモデル名（例：gemini-xxx-image）"
    override val settingsSaved = "✓ 保存しました"
    override val settingsTestConnectivity = "接続テスト"
    override val settingsTesting = "テスト中…"
    override val settingsBooxCardTitle = "BOOX 電子ペーパー・操作・診断"
    override val settingsOnyxDeviceTemplate = "Onyx デバイス：%s"
    override val settingsBooxSdkModeTitle = "BOOX SDK モード"
    override val settingsBooxSdkOff = "SDK オフ（標準）"
    override val settingsBooxSdkEpdOnly = "EPD 高速更新のみ"
    override val settingsBooxSdkFull = "フル（直描き）"
    override val settingsBooxSdkDesc = "「SDK オフ」は標準 Android 描画と同一；「EPD 高速更新のみ」は実色表示とはみ出し防止を維持；「フル（直描き）」はハードウェアペン層を有効にします。"
    override val settingsBooxAutoDesc = "ぬりえモードでは SDK オフ、お絵かきモードでは BOOX SDK 直描きを自動有効化します。"
    override val settingsRefreshModeTitle = "デフォルト更新モード"
    override val settingsRefreshRegalRec = "REGAL くっきり（推奨）"
    override val settingsSoundTitle = "効果音とお祝いサウンド"
    override val settingsSoundOff = "消音（デフォルト）"
    override val settingsSoundOn = "やさしい効果音"
    override val settingsPalmRejectionTitle = "誤タッチ防止"
    override val settingsInputBoth = "👆 指・ペン両用"
    override val settingsInputStylusOnly = "✍️ ペン専用"
    override val settingsStayInsideTitle = "はみ出し防止"
    override val settingsStayInsideOn = "🔒 はみ出さない"
    override val settingsStayInsideOff = "🎨 自由にぬる"
    override val settingsImportTitle = "ローカルから取り込み"
    override val settingsImportDesc = "ギャラリーやファイルから線画画像を選び、自動で二値化・ノイズ除去・線閉じして「AIマジック」へ追加します。"
    override val settingsImportButton = "📂 ギャラリー / ファイルから取り込む"
    override val settingsImportBusy = "取り込みと閉線画への変換中…"
    override val settingsImportDecodeError = "画像を読み込めませんでした"
    override val settingsImportTitleTemplate = "インポート · %s"
    override val settingsImportFailedTemplate = "取り込み失敗：%s"
    override val settingsDiagTitle = "診断"
    override val settingsDiagDescTemplate = "ペンの遅延、画面更新、BOOX ペン層の状態を記録します（直近 %1\$d 件、現在 %2\$d 件、絵の内容は含みません）。動作が重い時に数本描いてから書き出してください。"
    override val settingsDiagExport = "診断ログを保存"
    override val settingsDiagExporting = "書き出し中…"
    override val settingsDiagExportOkTemplate = "✓ %1\$d 件のログを %2\$s に保存しました"
    override val settingsDiagExportFailedTemplate = "✗ 保存失敗：%s"
    override val settingsDiagShare = "ログを共有"
    override val settingsDiagShareOkTemplate = "共有を開きました（%1\$d 件 · %2\$s）"
    override val settingsDiagShareLaunchFailedTemplate = "✗ 共有できませんでした：%s"
    override val settingsDiagShareFailedTemplate = "✗ 共有失敗：%s"
    override val diagCreateFileFailed = "ダウンロードファイルを作成できませんでした"
    override val diagWriteFailed = "ダウンロードフォルダに書き込めませんでした"
    override val diagShareChooserTitle = "診断ログを共有"
    override val galleryCreateFileFailed = "ギャラリーファイルを作成できませんでした"
    override val galleryWriteFailed = "ギャラリーに書き込めませんでした"

    override val feedbackCardTitle = "Agent フィードバック"
    override val feedbackSubtitleUnset = "Agent フィードバック用メールを設定すると、フィードバックと直近の診断ログをワンタップで送信できます。"
    override val feedbackSubtitleConfiguredTemplate = "送信先：%s"
    override val feedbackOpenButton = "✉️ フィードバックを送信"
    override val feedbackDialogTitle = "Agent にフィードバックを送信"
    override val feedbackSubjectPreviewTemplate = "件名：%s"
    override val feedbackEmailLabel = "Agent フィードバック用メール（端末内のみに保存）"
    override val feedbackEmailInvalid = "有効なメールアドレスを入力してください"
    override val feedbackEmailSaved = "✓ フィードバック用メールを保存しました"
    override val feedbackEmailCleared = "✓ フィードバック用メールを削除しました"
    override val feedbackSaveEmailButton = "メールを保存"
    override val feedbackSummaryLabel = "タイトル（任意）"
    override val feedbackSummaryPlaceholder = "不具合や要望の簡潔な説明"
    override val feedbackDetailsLabel = "問題の詳細"
    override val feedbackDetailsPlaceholder = "再現手順や期待する動作"
    override val feedbackContentRequired = "タイトル、詳細、または画像のいずれかを入力してください"
    override val feedbackAddImage = "📷 画像を追加（任意）"
    override val feedbackChangeImage = "📷 画像を変更"
    override val feedbackRemoveImage = "削除"
    override val feedbackIncludeLogsTitle = "直近約 10 分間の診断ログを添付"
    override val feedbackIncludeLogsDesc = "秘匿化された動作ログと直近のクラッシュ情報を添付します（作品やキーは含みません）"
    override val feedbackToggleOn = "オン"
    override val feedbackToggleOff = "オフ"
    override val feedbackSendButton = "フィードバックを送信"
    override val feedbackSending = "フィードバックを準備中…"
    override val feedbackChooserTitle = "メールアプリを選択"
    override val feedbackNoEmailApp = "この端末にメールアプリが見つかりません"
    override val feedbackImageAttachFailed = "選択した画像を読み込めませんでした"
    override val feedbackDefaultSummary = "フィードバック"
    override val feedbackImageOnlySummary = "画像フィードバック"

    override val einkModeNormal = "標準"
    override val einkModeRegal = "REGAL くっきり"
    override val einkModeFast = "高速"
    override val einkModeFull = "全画面更新"
    override val booxSdkModeOffShort = "SDK オフ"
    override val booxSdkModeEpdOnlyShort = "高速更新のみ"
    override val booxSdkModeFullShort = "フル（直描き）"
    override val booxStatusNotBooxTemplate = "BOOX 端末未検出（%1\$s %2\$s）· 標準 Android 更新モード"
    override val booxStatusSdkDisabledTemplate = "BOOX %s を検出 · BOOX SDK オフ（標準 Android 更新モード）"
    override val booxStatusSdkFailedTemplate = "BOOX 端末を検出しましたが Onyx SDK の初期化に失敗しました（%s）· 標準更新に切替"
    override val booxStatusUninitialized = "未初期化"
    override val booxStatusEpdTouchHelperTemplate = "BOOX %1\$s を検出 ✓ EPD 部分更新 + TouchHelper ハードウェア直描き（%2\$s）"
    override val booxStatusEpdOnlyReason = "「EPD 高速更新のみ」モード"
    override val booxStatusNoStylusReason = "スタイラス未検出または非 arm64 端末"
    override val booxStatusEpdTemplate = "BOOX %1\$s を検出 ✓ EPD 部分更新 · ハードウェア直描き無効（%2\$s）"
    override val booxTouchHelperMissedTemplate = "TouchHelper が %d ストローク連続で入力を返しませんでした"

    override val otaTitle = "ソフトウェア更新（GitHub OTA）"
    override val otaCurrentVersionTemplate = "現在 v%s"
    override val otaIdleDesc = "GitHub Releases の新バージョンを自動確認し、SHA-256 と署名検証後にワンタップで更新します。"
    override val otaCheckButton = "🔄 更新を確認"
    override val otaChecking = "GitHub に接続して更新を確認中…"
    override val otaUpToDateTemplate = "✓ 最新バージョンです（v%s）"
    override val otaRecheckButton = "🔄 再確認"
    override val otaAvailableTemplate = "🎉 新バージョンあり：%1\$s%2\$s"
    override val otaDownloadInstallButton = "⬇️ ダウンロードして更新"
    override val otaReleasePageButton = "🌐 リリース"
    override val otaDownloadingPctTemplate = "%1\$s をダウンロード中：%2\$d%%（%3\$s %4\$s%5\$s）"
    override val otaDownloadingNoPctTemplate = "%1\$s をダウンロード中：%2\$s %3\$s%4\$s"
    override val otaCancelDownloadButton = "ダウンロードを中止"
    override val otaVerifying = "パッケージの整合性と署名を検証中…"
    override val otaReadyTemplate = "✓ %s のダウンロードと署名検証が完了しました"
    override val otaInstallNowTemplate = "📦 %s を今すぐインストール"
    override val otaRetryButton = "🔄 再試行"
    override val otaInstallerLaunched = "システムインストーラーを起動しました"
    override val otaUnknownSourcesHint = "「提供元不明のアプリ」を許可してください。戻ると自動でインストールを開始します"
    override val updateApkReadInstalledFailed = "インストール済みアプリの情報を読み取れません"
    override val updateApkParseFailed = "APK の解析に失敗しました。ファイルが破損している可能性があります"
    override val updateApkPackageMismatchTemplate = "APK のパッケージ名が一致しません (%s)"
    override val updateApkDowngradeTemplate = "新パッケージのバージョンコード (%1\$d) が現在 (%2\$d) より古いため中止しました"
    override val updateApkSignatureMismatch = "APK の署名が現在のアプリと一致しないためインストールを中止しました"
    override val updateFoundNoAssetTemplate = "%s が見つかりましたが APK ファイルがまだ添付されていません"
    override val updateCheckFailed = "更新の確認に失敗しました"
    override val updateDownloadFailed = "ダウンロードに失敗しました"
    override val updateNoVerifiedApk = "検証済みのインストーラーがありません"
    override val updateCachedApkCleared = "キャッシュされた APK が削除されました。再度更新を確認してください"
    override val updateApkMissing = "APK ファイルが見つかりません。再度ダウンロードしてください"
    override val updateLaunchInstallerFailed = "システムインストーラーを起動できませんでした"
    override val updateErrRateLimited = "GitHub のリクエスト制限に達しました。しばらくしてから再試行してください"
    override val updateErrVerifyFailed = "パッケージの署名またはチェックサム検証に失敗しました"
    override val updateErrInsecureUrl = "安全でない更新 URL をブロックしました"
    override val updateErrTimeout = "GitHub への接続がタイムアウトしました。ネットワークを確認してください"
    override val updateErrNotFound = "GitHub に公開済みリリースがまだありません"
    override val updateErrNoAsset = "このリリースには APK ファイルが添付されていません"
    override val updateErrCorruptDownload = "ダウンロードしたパッケージが不完全または破損しています"
    override val updateErrBadJson = "GitHub のリリース情報を解析できませんでした"
    override val updateErrCancelled = "更新をキャンセルしました"
    override val updateErrNetwork = "GitHub に接続できませんでした"
    override val updateErrCannotReachGithub = "GitHub に接続できません（ネットワークを確認してください）"

    override val crayons = mapOf(
        "black" to "くろ",
        "dark_gray" to "こいグレー",
        "mid_gray" to "グレー",
        "light_gray" to "うすいグレー",
        "white" to "しろ",
        "red" to "あか",
        "green" to "みどり",
        "navy_blue" to "こんいろ",
        "aqua" to "みずいろ",
        "violet" to "あかむらさき",
        "orange" to "オレンジ",
        "lemon" to "レモンいろ",
        "dark_green" to "ふかみどり",
        "purple" to "むらさき",
        "sky_blue" to "そらいろ",
        "orange_red" to "しゅいろ",
    )

    override val cdBack = "戻る"
    override val cdCrayon = "クレヨン"
    override val cdPaintBucket = "バケツ塗り"
    override val cdEraser = "消しゴム"
    override val cdClipLocked = "はみ出し防止オン"
    override val cdClipUnlocked = "自由塗り"
    override val cdUndo = "元に戻す"
    override val cdClearGhosting = "残像クリア"
    override val cdSaveExport = "保存して書き出し"
    override val cdResetCanvas = "キャンバスをリセット"
    override val cdStylusOnly = "ペン専用"
    override val cdFingerAndStylus = "指とペン両用"
    override val cdCollapseMoreColors = "カラーパレットを閉じる"
    override val cdExpandMoreColors = "もっと色を見る"
    override val cdShowRef = "見本を表示"
    override val cdRefImage = "カラー見本画像"
    override val cdParentLock = "保護者ロック"
    override val cdParentSettings = "保護者設定"
    override val cdNewVersion = "新バージョン"
    override val cdMyWorks = "作品"
    override val cdStar = "ほし"
    override val cdPrevPage = "前のページ"
    override val cdNextPage = "次のページ"
    override val cdNewColoringPage = "新しいぬりえを作る"
    override val cdBackspace = "1文字消す"
}
