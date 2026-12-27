package dev.xiaonuoboard.app.writing

import android.content.Context
import android.graphics.Bitmap
import dev.xiaonuoboard.app.data.BitmapIO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class WritingProgressIndex(val items: List<WritingCardProgress> = emptyList())

/**
 * Persists per-card handwriting paint layers (`filesDir/writing_progress/{packId}__{cardId}.png`)
 * and auto-grade best scores (`index.json`).
 */
class WritingProgressRepository internal constructor(
    workDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(File(context.filesDir, "writing_progress"))

    private val dir = workDir.apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private val state = MutableStateFlow(loadIndex())
    val progressByKey: StateFlow<Map<String, WritingCardProgress>> = state.asStateFlow()

    private fun loadIndex(): Map<String, WritingCardProgress> = runCatching {
        json.decodeFromString(WritingProgressIndex.serializer(), indexFile.readText()).items
            .associateBy { it.key }
    }.getOrDefault(emptyMap())

    private fun persist(map: Map<String, WritingCardProgress>) {
        val sorted = map.values.sortedByDescending { it.updatedAt }
        val tmp = File(dir, "index.json.tmp")
        tmp.writeText(json.encodeToString(WritingProgressIndex.serializer(), WritingProgressIndex(sorted)))
        if (!tmp.renameTo(indexFile)) {
            tmp.copyTo(indexFile, overwrite = true); tmp.delete()
        }
        state.value = map
    }

    fun paintFile(packId: String, cardId: String): File =
        File(dir, "${WritingCardProgress.progressKey(packId, cardId)}.png")

    fun get(packId: String, cardId: String): WritingCardProgress? =
        state.value[WritingCardProgress.progressKey(packId, cardId)]

    fun loadPaint(packId: String, cardId: String): Bitmap? =
        paintFile(packId, cardId).takeIf { it.exists() }?.let { f ->
            BitmapIO.decode(f.inputStream())
        }

    fun savePaint(packId: String, cardId: String, paint: Bitmap) = synchronized(lock) {
        BitmapIO.savePng(paint, paintFile(packId, cardId))
        val key = WritingCardProgress.progressKey(packId, cardId)
        val existing = state.value[key]
        val updated = existing?.copy(updatedAt = clock(), practiced = true)
            ?: WritingCardProgress(packId = packId, cardId = cardId, updatedAt = clock(), practiced = true)
        persist(state.value + (key to updated))
    }

    fun recordGrade(packId: String, cardId: String, score: Int, stars: Int): WritingCardProgress = synchronized(lock) {
        val clamped = score.coerceIn(0, 100)
        val key = WritingCardProgress.progressKey(packId, cardId)
        val existing = state.value[key]
        val best = maxOf(existing?.bestScore ?: 0, clamped)
        val bestStars = maxOf(existing?.stars ?: 0, stars.coerceIn(0, 3))
        val updated = WritingCardProgress(
            packId = packId,
            cardId = cardId,
            updatedAt = clock(),
            bestScore = best,
            lastScore = clamped,
            stars = bestStars,
            practiced = true,
        )
        persist(state.value + (key to updated))
        updated
    }

    fun clearCard(packId: String, cardId: String) = synchronized(lock) {
        paintFile(packId, cardId).delete()
        val key = WritingCardProgress.progressKey(packId, cardId)
        if (key in state.value) {
            persist(state.value - key)
        }
    }
}
