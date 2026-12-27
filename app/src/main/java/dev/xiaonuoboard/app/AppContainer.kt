package dev.xiaonuoboard.app

import android.content.Context
import dev.xiaonuoboard.app.ai.AiPipeline
import dev.xiaonuoboard.app.ai.GeminiImageClient
import dev.xiaonuoboard.app.data.ArtworkRepository
import dev.xiaonuoboard.app.data.ArtworkSaveCoordinator
import dev.xiaonuoboard.app.data.CharacterRepository
import dev.xiaonuoboard.app.data.PageRepository
import dev.xiaonuoboard.app.data.SettingsStore
import dev.xiaonuoboard.app.eink.DiagLog
import dev.xiaonuoboard.app.update.UpdateManager
import dev.xiaonuoboard.app.writing.WritingPackRepository
import dev.xiaonuoboard.app.writing.WritingProgressRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual DI container (keeps the APK lean; no DI framework needed for a single-activity app). */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val settings = SettingsStore(appContext)
    val pages = PageRepository(appContext)
    val characters = CharacterRepository(appContext)
    val artworks = ArtworkRepository(appContext)
    val writingPacks = WritingPackRepository(appContext)
    val writingProgress = WritingProgressRepository(appContext)
    val gemini = GeminiImageClient({ settings.current.geminiConfig() })
    val aiPipeline = AiPipeline(gemini)
    val updater = UpdateManager(appContext, settings)
    /** Outlives screens so auto-saves / exports finish even after navigating away. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Per-artwork latest-wins serialized save worker on [appScope]. */
    val artworkSaver = ArtworkSaveCoordinator(appScope)

    init {
        // Works drawn on the built-in pictures (no longer shipped) cannot be opened any more: drop them.
        val removed = artworks.deleteWhere { !PageRepository.isCustomPageId(it.pageId) }
        if (removed > 0) DiagLog.log(DiagLog.APP) { "removed $removed works of built-in pictures" }
    }
}
