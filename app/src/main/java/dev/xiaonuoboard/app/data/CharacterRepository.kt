package dev.xiaonuoboard.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

/** A user-imported reference character stored under `filesDir/characters/`. */
@Serializable
data class RefCharacter(
    val id: String,
    val name: String,
    val createdAt: Long,
)

@Serializable
private data class CharacterIndex(val characters: List<RefCharacter> = emptyList())

/**
 * User-managed reference character library (never bundled in the APK).
 * Images are stored as white-flattened JPEGs (longest side ≤ [MAX_DIM], quality [JPEG_QUALITY])
 * in `filesDir/characters/{id}.jpg` alongside `index.json` sorted oldest first.
 */
class CharacterRepository internal constructor(
    workDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(File(context.filesDir, "characters"))

    private val dir = workDir.apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val lock = Any()

    private val state = MutableStateFlow(loadIndex())
    val characters: StateFlow<List<RefCharacter>> = state.asStateFlow()

    private fun loadIndex(): List<RefCharacter> = runCatching {
        json.decodeFromString(CharacterIndex.serializer(), indexFile.readText()).characters
    }.getOrDefault(emptyList())
        .filter { imageFile(it.id).exists() }
        .sortedBy { it.createdAt }

    private fun persist(list: List<RefCharacter>) {
        val sorted = list.sortedBy { it.createdAt }
        val tmp = File(dir, "index.json.tmp")
        tmp.writeText(json.encodeToString(CharacterIndex.serializer(), CharacterIndex(sorted)))
        if (!tmp.renameTo(indexFile)) {
            tmp.copyTo(indexFile, overwrite = true)
            tmp.delete()
        }
        state.value = sorted
    }

    fun imageFile(id: String): File = File(dir, "$id.jpg")

    fun find(id: String): RefCharacter? = state.value.firstOrNull { it.id == id }

    fun isNameAvailable(name: String, excludeId: String? = null): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        return state.value.none { it.id != excludeId && it.name.equals(trimmed, ignoreCase = true) }
    }

    /** [base] if it is free, otherwise the first free "base 2", "base 3" … (a blank base gives "1", "2" …). */
    fun uniqueName(base: String): String {
        val trimmed = base.trim()
        if (trimmed.isNotEmpty() && isNameAvailable(trimmed)) return trimmed
        var n = if (trimmed.isEmpty()) 1 else 2
        while (true) {
            val candidate = if (trimmed.isEmpty()) "$n" else "$trimmed $n"
            if (isNameAvailable(candidate)) return candidate
            n++
        }
    }

    /** Imports [src] as a named character (does not recycle [src]). */
    fun add(name: String, src: Bitmap): RefCharacter =
        addWith(name) { file -> writeJpeg(src, file) }

    internal fun addWith(name: String, writeImage: (File) -> Unit): RefCharacter = synchronized(lock) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Character name cannot be blank" }
        require(isNameAvailable(trimmed)) { "Character name already exists: $trimmed" }
        val now = clock()
        var id: String
        do {
            id = "c_${now}_${(0..999).random()}"
        } while (state.value.any { it.id == id } || imageFile(id).exists())
        val imgFile = imageFile(id)
        try {
            writeImage(imgFile)
        } catch (t: Throwable) {
            imgFile.delete()
            throw t
        }
        val entry = RefCharacter(id = id, name = trimmed, createdAt = now)
        persist(state.value + entry)
        entry
    }

    /** Renames [id] to [newName]; returns `false` if missing, blank, or colliding (case-insensitive). */
    fun rename(id: String, newName: String): Boolean = synchronized(lock) {
        val trimmed = newName.trim()
        if (state.value.none { it.id == id }) return false
        if (!isNameAvailable(trimmed, excludeId = id)) return false
        persist(state.value.map { if (it.id == id) it.copy(name = trimmed) else it })
        true
    }

    fun delete(id: String) = synchronized(lock) {
        imageFile(id).delete()
        persist(state.value.filterNot { it.id == id })
    }

    private fun writeJpeg(src: Bitmap, file: File) {
        val maxSide = maxOf(src.width, src.height).coerceAtLeast(1)
        val scale = minOf(1f, MAX_DIM.toFloat() / maxSide)
        val tw = (src.width * scale).toInt().coerceAtLeast(1)
        val th = (src.height * scale).toInt().coerceAtLeast(1)
        val flattened = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(flattened)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(src, null, Rect(0, 0, tw, th), Paint(Paint.FILTER_BITMAP_FLAG))
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(tmp).use { out ->
                flattened.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        } finally {
            flattened.recycle()
        }
    }

    companion object {
        const val MAX_DIM = 1024
        const val JPEG_QUALITY = 92
        const val MAX_NAME_CHARS = 24
    }
}
