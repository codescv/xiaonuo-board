package dev.xiaonuoboard.app.data

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicLong

@Serializable
enum class CanvasMode { COLORING, DRAWING }

@Serializable
data class Artwork(
    val id: String,
    val pageId: String,
    val pageTitle: String,
    /** Copy number of this template ("#1", "#2" …). */
    val copyNo: Int,
    val createdAt: Long,
    val updatedAt: Long,
    /** Coloring fill progress (0..1); drawing saves never overwrite this. */
    val progress: Float = 0f,
    val exported: Boolean = false,
    val hasDrawing: Boolean = false,
) {
    val completed: Boolean get() = progress >= 0.9f
}

@Serializable
private data class ArtworkIndex(val works: List<Artwork> = emptyList())

/**
 * "我的作品": multiple artwork copies per template. Each work holds two independent paint layers:
 * - Coloring: `filesDir/works/{id}.png` and `{id}_thumb.png`
 * - Drawing:  `filesDir/works/{id}_draw.png` and `{id}_draw_thumb.png`
 */
class ArtworkRepository internal constructor(
    workDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(File(context.filesDir, "works"))

    private val dir = workDir.apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val revisionCounter = AtomicLong(0L)
    /** Highest committed save revision per (artwork id, mode) (guards against out-of-order overwrites). */
    private val lastSavedRevision = HashMap<String, Long>()

    private val state = MutableStateFlow(loadIndex())
    val works: StateFlow<List<Artwork>> = state.asStateFlow()

    /** Allocates a strictly increasing save revision token (monotonic across screen reopens). */
    fun nextSaveRevision(): Long = revisionCounter.incrementAndGet()

    private fun revKey(id: String, mode: CanvasMode) = "$id:${mode.name}"

    private fun loadIndex(): List<Artwork> = runCatching {
        json.decodeFromString(ArtworkIndex.serializer(), indexFile.readText()).works
    }.getOrDefault(emptyList()).sortedByDescending { it.updatedAt }

    private fun persist(list: List<Artwork>) {
        val sorted = list.sortedByDescending { it.updatedAt }
        val tmp = File(dir, "index.json.tmp")
        tmp.writeText(json.encodeToString(ArtworkIndex.serializer(), ArtworkIndex(sorted)))
        if (!tmp.renameTo(indexFile)) {
            tmp.copyTo(indexFile, overwrite = true); tmp.delete()
        }
        state.value = sorted
    }

    fun paintFile(id: String, mode: CanvasMode = CanvasMode.COLORING): File =
        if (mode == CanvasMode.DRAWING) File(dir, "${id}_draw.png") else File(dir, "$id.png")

    fun thumbFile(id: String, mode: CanvasMode = CanvasMode.COLORING): File =
        if (mode == CanvasMode.DRAWING) File(dir, "${id}_draw_thumb.png") else File(dir, "${id}_thumb.png")

    fun hasLayer(id: String, mode: CanvasMode): Boolean = paintFile(id, mode).exists()

    fun get(id: String): Artwork? = state.value.firstOrNull { it.id == id }

    fun latestFor(pageId: String): Artwork? =
        state.value.filter { it.pageId == pageId }.maxByOrNull { it.updatedAt }

    fun hasWork(pageId: String): Boolean = state.value.any { it.pageId == pageId }

    fun create(page: ColoringPage): Artwork = synchronized(lock) {
        val now = clock()
        val copyNo = (state.value.filter { it.pageId == page.id }.maxOfOrNull { it.copyNo } ?: 0) + 1
        var id: String
        do {
            id = "w_${now}_${(0..999).random()}"
        } while (state.value.any { it.id == id })
        val art = Artwork(id, page.id, page.title, copyNo, now, now)
        persist(state.value + art)
        art
    }

    /**
     * Auto-save of one paint layer (call off the main thread).
     *
     * Returns `true` if committed, or `false` if skipped because the artwork was deleted while this
     * save was in flight or a newer [revision] for the same [mode] has already been committed.
     */
    fun save(
        id: String,
        paint: Bitmap,
        thumb: Bitmap?,
        progress: Float,
        revision: Long? = null,
        mode: CanvasMode = CanvasMode.COLORING,
    ): Boolean = saveFiles(
        id = id,
        progress = progress,
        revision = revision,
        mode = mode,
        writePaint = { file -> BitmapIO.savePng(paint, file) },
        writeThumb = thumb?.let { bmp -> { file -> BitmapIO.savePng(bmp, file) } },
    )

    internal fun saveFiles(
        id: String,
        progress: Float,
        revision: Long? = null,
        mode: CanvasMode = CanvasMode.COLORING,
        writePaint: (File) -> Unit,
        writeThumb: ((File) -> Unit)? = null,
    ): Boolean = synchronized(lock) {
        // Delete guard: skip if the artwork was deleted while this save was in flight so we never
        // resurrect orphaned paint/thumb files or re-touch index.json.
        if (state.value.none { it.id == id }) return false

        // Monotonic revision guard scoped per (id, mode): never allow an older snapshot of the same
        // layer to overwrite a newer save, while letting coloring and drawing commit independently.
        val key = revKey(id, mode)
        if (revision != null) {
            val prevRev = lastSavedRevision[key]
            if (prevRev != null && revision <= prevRev) return false
        }

        writePaint(paintFile(id, mode))
        writeThumb?.invoke(thumbFile(id, mode))
        if (revision != null) {
            lastSavedRevision[key] = revision
        }
        val now = clock()
        val list = state.value.map { art ->
            if (art.id != id) art
            else art.copy(
                updatedAt = now,
                progress = if (mode == CanvasMode.COLORING) progress else art.progress,
                hasDrawing = art.hasDrawing || mode == CanvasMode.DRAWING,
            )
        }
        persist(list)
        true
    }

    fun markExported(id: String) = synchronized(lock) {
        if (state.value.none { it.id == id }) return
        persist(state.value.map { if (it.id == id) it.copy(exported = true) else it })
    }

    fun delete(id: String) = synchronized(lock) {
        for (m in CanvasMode.entries) {
            lastSavedRevision.remove(revKey(id, m))
            paintFile(id, m).delete()
            thumbFile(id, m).delete()
        }
        persist(state.value.filterNot { it.id == id })
    }

    /** Deletes every work matching [predicate] (both layers' files + index entry); returns how many were removed. */
    fun deleteWhere(predicate: (Artwork) -> Boolean): Int = synchronized(lock) {
        val doomed = state.value.filter(predicate)
        if (doomed.isEmpty()) return 0
        for (art in doomed) {
            for (m in CanvasMode.entries) {
                lastSavedRevision.remove(revKey(art.id, m))
                paintFile(art.id, m).delete()
                thumbFile(art.id, m).delete()
            }
        }
        persist(state.value - doomed.toSet())
        doomed.size
    }

    fun loadPaint(id: String, mode: CanvasMode = CanvasMode.COLORING): Bitmap? =
        paintFile(id, mode).takeIf { it.exists() }?.let { f ->
            BitmapIO.decode(f.inputStream())
        }
}
