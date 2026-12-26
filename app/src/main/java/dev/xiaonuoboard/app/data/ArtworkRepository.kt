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
    /** Copy number of this template ("#1", "#2" …) scoped per [mode]. */
    val copyNo: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val progress: Float = 0f,
    val exported: Boolean = false,
    val mode: CanvasMode = CanvasMode.COLORING,
) {
    val completed: Boolean get() = mode == CanvasMode.COLORING && progress >= 0.9f
}

@Serializable
private data class ArtworkIndex(val works: List<Artwork> = emptyList())

/**
 * "我的作品": multiple artwork copies per template. Paint layers are stored as transparent PNGs in
 * `filesDir/works/{id}.png` alongside a JSON index; a small composite thumbnail `{id}_thumb.png`
 * is written for the gallery.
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
    /** Highest committed save revision per artwork id (guards against out-of-order overwrites). */
    private val lastSavedRevision = HashMap<String, Long>()

    private val state = MutableStateFlow(loadIndex())
    val works: StateFlow<List<Artwork>> = state.asStateFlow()

    /** Allocates a strictly increasing save revision token (monotonic across screen reopens). */
    fun nextSaveRevision(): Long = revisionCounter.incrementAndGet()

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

    fun paintFile(id: String) = File(dir, "$id.png")
    fun thumbFile(id: String) = File(dir, "${id}_thumb.png")

    fun get(id: String): Artwork? = state.value.firstOrNull { it.id == id }

    fun latestFor(pageId: String, mode: CanvasMode? = null): Artwork? =
        state.value.filter { it.pageId == pageId && (mode == null || it.mode == mode) }.maxByOrNull { it.updatedAt }

    fun hasWork(pageId: String): Boolean = state.value.any { it.pageId == pageId }

    fun create(page: ColoringPage, mode: CanvasMode = CanvasMode.COLORING): Artwork = synchronized(lock) {
        val now = clock()
        val copyNo = (state.value.filter { it.pageId == page.id && it.mode == mode }.maxOfOrNull { it.copyNo } ?: 0) + 1
        var id: String
        do {
            id = "w_${now}_${(0..999).random()}"
        } while (state.value.any { it.id == id })
        val art = Artwork(id, page.id, page.title, copyNo, now, now, mode = mode)
        persist(state.value + art)
        art
    }

    /**
     * Auto-save of the paint layer (call off the main thread).
     *
     * Returns `true` if committed, or `false` if skipped because the artwork was deleted while this
     * save was in flight or a newer [revision] has already been committed.
     */
    fun save(
        id: String,
        paint: Bitmap,
        thumb: Bitmap?,
        progress: Float,
        revision: Long? = null,
    ): Boolean = saveFiles(
        id = id,
        progress = progress,
        revision = revision,
        writePaint = { file -> BitmapIO.savePng(paint, file) },
        writeThumb = thumb?.let { bmp -> { file -> BitmapIO.savePng(bmp, file) } },
    )

    internal fun saveFiles(
        id: String,
        progress: Float,
        revision: Long? = null,
        writePaint: (File) -> Unit,
        writeThumb: ((File) -> Unit)? = null,
    ): Boolean = synchronized(lock) {
        // Delete guard: skip if the artwork was deleted while this save was in flight so we never
        // resurrect orphaned {id}.png / {id}_thumb.png files or re-touch index.json.
        if (state.value.none { it.id == id }) return false

        // Monotonic revision guard: never allow an older snapshot to overwrite a newer save.
        if (revision != null) {
            val prevRev = lastSavedRevision[id]
            if (prevRev != null && revision <= prevRev) return false
        }

        writePaint(paintFile(id))
        writeThumb?.invoke(thumbFile(id))
        if (revision != null) {
            lastSavedRevision[id] = revision
        }
        val now = clock()
        val list = state.value.map { if (it.id == id) it.copy(updatedAt = now, progress = progress) else it }
        persist(list)
        true
    }

    fun markExported(id: String) = synchronized(lock) {
        if (state.value.none { it.id == id }) return
        persist(state.value.map { if (it.id == id) it.copy(exported = true) else it })
    }

    fun delete(id: String) = synchronized(lock) {
        lastSavedRevision.remove(id)
        paintFile(id).delete()
        thumbFile(id).delete()
        persist(state.value.filterNot { it.id == id })
    }

    /** Deletes every work matching [predicate] (files + index entry); returns how many were removed. */
    fun deleteWhere(predicate: (Artwork) -> Boolean): Int = synchronized(lock) {
        val doomed = state.value.filter(predicate)
        if (doomed.isEmpty()) return 0
        for (art in doomed) {
            lastSavedRevision.remove(art.id)
            paintFile(art.id).delete()
            thumbFile(art.id).delete()
        }
        persist(state.value - doomed.toSet())
        doomed.size
    }

    fun loadPaint(id: String): Bitmap? = paintFile(id).takeIf { it.exists() }?.let { f ->
        BitmapIO.decode(f.inputStream())
    }
}
