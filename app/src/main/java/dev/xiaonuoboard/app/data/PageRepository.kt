package dev.xiaonuoboard.app.data

import android.content.Context
import android.graphics.Bitmap
import dev.xiaonuoboard.app.engine.PaletteExtractor
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Metadata stored next to each AI-generated / imported picture (`filesDir/ai_packs/{id}/meta.json`). */
@Serializable
data class CustomPageMeta(
    val id: String,
    val title: String,
    val source: String,
    val createdAt: Long,
    val palette: List<String> = emptyList(),
    val hasRef: Boolean = true,
    val regions: Int = 0,
    val characters: List<String> = emptyList(),
    val prompt: String = "",
    /** English picture description the image model was given (characters as `{C1}`, `{C2}` …). */
    val subject: String = "",
)

enum class PageSource { AI, IMPORTED }

/** A coloring picture: line art + optional pixel-aligned colored reference, both files on disk. */
data class ColoringPage(
    val id: String,
    val title: String,
    /** Absolute file path of the line art. */
    val linePath: String,
    /** Absolute file path of the colored reference, if any. */
    val refPath: String?,
    val source: PageSource,
    val palette: List<Int> = emptyList(),
    /** Reference characters (library ids) the picture was generated from. */
    val characterIds: List<String> = emptyList(),
)

/**
 * The coloring pictures: AI-generated pictures (permanent offline cache in `filesDir/ai_packs/`)
 * and locally imported images. Nothing is bundled with the app.
 */
class PageRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    val aiDir: File get() = File(context.filesDir, "ai_packs").apply { mkdirs() }

    /** Every saved picture, newest first. */
    fun customPages(): List<ColoringPage> {
        val dirs = aiDir.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val meta = runCatching {
                json.decodeFromString(CustomPageMeta.serializer(), File(dir, "meta.json").readText())
            }.getOrNull() ?: return@mapNotNull null
            val line = File(dir, "line.png")
            if (!line.exists()) return@mapNotNull null
            val ref = File(dir, "ref.png").takeIf { it.exists() }
            meta.createdAt to ColoringPage(
                id = meta.id,
                title = meta.title,
                linePath = line.absolutePath,
                refPath = ref?.absolutePath,
                source = if (meta.source == "imported") PageSource.IMPORTED else PageSource.AI,
                palette = meta.palette.mapNotNull { PaletteExtractor.parseHex(it) },
                characterIds = meta.characters,
            )
        }.sortedByDescending { it.first }.map { it.second }
    }

    fun findPage(id: String): ColoringPage? = customPages().firstOrNull { it.id == id }

    /** Persists a new picture (AI result or local import). Bitmaps must already be 1200×1600. */
    fun saveCustomPage(
        title: String,
        line: Bitmap,
        ref: Bitmap?,
        source: String,
        regions: Int,
        characters: List<String> = emptyList(),
        prompt: String = "",
        subject: String = "",
    ): ColoringPage {
        val id = "${if (source == "imported") "imp" else "ai"}_${System.currentTimeMillis()}"
        val dir = File(aiDir, id).apply { mkdirs() }
        BitmapIO.savePng(line, File(dir, "line.png"))
        val palette = ref?.let { PaletteExtractor.extract(BitmapIO.pixels(it), stride = 3) } ?: emptyList()
        if (ref != null) BitmapIO.savePng(ref, File(dir, "ref.png"))
        val meta = CustomPageMeta(
            id = id, title = title, source = source, createdAt = System.currentTimeMillis(),
            palette = palette.map { PaletteExtractor.toHex(it) }, hasRef = ref != null, regions = regions,
            characters = characters, prompt = prompt, subject = subject,
        )
        File(dir, "meta.json").writeText(json.encodeToString(CustomPageMeta.serializer(), meta))
        return findPage(id)!!
    }

    fun deleteCustomPage(id: String) {
        File(aiDir, id).takeIf { it.isDirectory && id.isNotBlank() }?.deleteRecursively()
    }

    companion object {
        /** AI / imported pictures have `ai_…` / `imp_…` ids; any other id belonged to the removed built-in packs. */
        fun isCustomPageId(id: String): Boolean = id.startsWith("ai_") || id.startsWith("imp_")
    }
}
