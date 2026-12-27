package dev.xiaonuoboard.app.writing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Loads extensible writing packs from:
 *  1. Built-in APK assets: `assets/writing_packs/{packId}/pack.json` (ships English Alphabet A–Z only).
 *  2. External user packs: `filesDir/writing_packs/{packId}/pack.json` (e.g. future Numbers / Hanzi packs,
 *     added via folder or [importPackZip]).
 *
 * Each card can supply a vector `.svg` illustration, a raster `.png`/`.webp`/`.jpg` illustration, or BOTH.
 */
class WritingPackRepository internal constructor(
    private val externalDir: File,
    private val assetList: (String) -> List<String>,
    private val assetOpen: (String) -> InputStream,
) {
    constructor(context: Context) : this(
        externalDir = File(context.filesDir, "writing_packs"),
        assetList = { path ->
            try {
                context.assets.list(path)?.toList().orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
        },
        assetOpen = { path -> context.assets.open(path) },
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val state = MutableStateFlow(scanAll())
    val packs: StateFlow<List<WritingPack>> = state.asStateFlow()

    fun reload() = synchronized(lock) {
        state.value = scanAll()
    }

    fun findPack(packId: String): WritingPack? = state.value.firstOrNull { it.id == packId }

    fun findCard(packId: String, cardId: String): Pair<WritingPack, WritingCard>? {
        val pack = findPack(packId) ?: return null
        val card = pack.cards.firstOrNull { it.id == cardId } ?: return null
        return pack to card
    }

    private fun scanAll(): List<WritingPack> {
        val result = ArrayList<WritingPack>()
        val seenIds = HashSet<String>()

        // 1. Built-in packs under assets/writing_packs/
        for (dirName in assetList(ASSET_ROOT).sorted()) {
            val base = "$ASSET_ROOT/$dirName"
            val manifest = runCatching {
                assetOpen("$base/$MANIFEST_NAME").bufferedReader().use {
                    json.decodeFromString(WritingPackManifest.serializer(), it.readText())
                }
            }.getOrNull() ?: continue
            if (manifest.id.isNotBlank() && manifest.cards.isNotEmpty() && seenIds.add(manifest.id)) {
                result += WritingPack(manifest, builtIn = true, rootPath = base)
            }
        }

        // 2. External user-installed packs under filesDir/writing_packs/
        externalDir.mkdirs()
        val extDirs = externalDir.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }.orEmpty()
        for (dir in extDirs) {
            val mfFile = File(dir, MANIFEST_NAME)
            if (!mfFile.isFile) continue
            val manifest = runCatching {
                json.decodeFromString(WritingPackManifest.serializer(), mfFile.readText())
            }.getOrNull() ?: continue
            if (manifest.id.isNotBlank() && manifest.cards.isNotEmpty()) {
                // External pack overrides a built-in pack with the same id if explicitly imported.
                result.removeAll { it.id == manifest.id }
                seenIds.add(manifest.id)
                result += WritingPack(manifest, builtIn = false, rootPath = dir.absolutePath)
            }
        }
        return result
    }

    /**
     * Loads a card's illustration in the preferred [format], falling back to the other format if
     * only one is bundled in the pack.
     */
    fun loadIllustrationBitmap(
        pack: WritingPack,
        card: WritingCard,
        format: WritingIllustrationFormat,
        sizePx: Int = 256,
    ): Bitmap? {
        val ordered = when (format) {
            WritingIllustrationFormat.VECTOR -> listOf(WritingIllustrationFormat.VECTOR, WritingIllustrationFormat.PNG)
            WritingIllustrationFormat.PNG -> listOf(WritingIllustrationFormat.PNG, WritingIllustrationFormat.VECTOR)
        }
        for (fmt in ordered) {
            when (fmt) {
                WritingIllustrationFormat.VECTOR -> {
                    val rel = card.svgAsset ?: continue
                    val svgText = readTextAsset(pack, rel) ?: continue
                    return runCatching { SimpleSvgRenderer.renderToBitmap(svgText, sizePx, sizePx) }.getOrNull()
                }
                WritingIllustrationFormat.PNG -> {
                    val rel = card.pngAsset ?: continue
                    val bytes = readBytesAsset(pack, rel) ?: continue
                    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }
        }
        return null
    }

    fun readTextAsset(pack: WritingPack, relativePath: String): String? {
        val clean = sanitizeRelativePath(relativePath) ?: return null
        return runCatching {
            if (pack.builtIn) {
                assetOpen("${pack.rootPath}/$clean").bufferedReader().use { it.readText() }
            } else {
                val f = safeChildFile(File(pack.rootPath), clean) ?: return null
                f.takeIf { it.isFile }?.readText()
            }
        }.getOrNull()
    }

    fun readBytesAsset(pack: WritingPack, relativePath: String): ByteArray? {
        val clean = sanitizeRelativePath(relativePath) ?: return null
        return runCatching {
            if (pack.builtIn) {
                assetOpen("${pack.rootPath}/$clean").use { it.readBytes() }
            } else {
                val f = safeChildFile(File(pack.rootPath), clean) ?: return null
                f.takeIf { it.isFile }?.readBytes()
            }
        }.getOrNull()
    }

    /**
     * Imports an external writing pack `.zip` containing a `pack.json` manifest and optional
     * `svg/` / `png/` illustrations. Validates against Zip Slip path traversal and archive bombs.
     */
    fun importPackZip(zipStream: InputStream): WritingPack = synchronized(lock) {
        externalDir.mkdirs()
        val staging = File(externalDir, ".import_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            var totalBytes = 0L
            var entryCount = 0
            ZipInputStream(zipStream).use { zis ->
                val buf = ByteArray(8192)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) error("Pack archive has too many files")
                    val name = entry.name.replace('\\', '/').trimStart('/')
                    if (name.isEmpty() || name.contains("..")) error("Unsafe path in pack archive: $name")
                    val out = safeChildFile(staging, name) ?: error("Unsafe path in pack archive: $name")
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { fos ->
                            while (true) {
                                val read = zis.read(buf)
                                if (read <= 0) break
                                totalBytes += read
                                if (totalBytes > MAX_ZIP_BYTES) error("Pack archive exceeds size limit")
                                fos.write(buf, 0, read)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
            // Locate pack.json either at archive root or inside a single top-level directory.
            val packRoot = when {
                File(staging, MANIFEST_NAME).isFile -> staging
                else -> staging.listFiles()?.firstOrNull { it.isDirectory && File(it, MANIFEST_NAME).isFile }
                    ?: error("pack.json not found in archive")
            }
            val manifest = json.decodeFromString(WritingPackManifest.serializer(), File(packRoot, MANIFEST_NAME).readText())
            val safeId = manifest.id.trim()
            if (!SAFE_ID_REGEX.matches(safeId)) error("Invalid pack id: $safeId")
            if (manifest.cards.isEmpty()) error("Pack has no cards")

            val dest = File(externalDir, safeId)
            if (dest.exists()) dest.deleteRecursively()
            if (packRoot == staging) {
                if (!staging.renameTo(dest)) {
                    staging.copyRecursively(dest, overwrite = true)
                    staging.deleteRecursively()
                }
            } else {
                if (!packRoot.renameTo(dest)) {
                    packRoot.copyRecursively(dest, overwrite = true)
                }
                staging.deleteRecursively()
            }
            state.value = scanAll()
            findPack(safeId) ?: error("Failed to load imported pack $safeId")
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
    }

    fun deleteExternalPack(packId: String): Boolean = synchronized(lock) {
        val pack = findPack(packId) ?: return false
        if (pack.builtIn) return false
        val deleted = File(pack.rootPath).deleteRecursively()
        state.value = scanAll()
        deleted
    }

    private fun sanitizeRelativePath(rel: String): String? {
        val normalized = rel.replace('\\', '/').trim().trimStart('/')
        if (normalized.isEmpty() || normalized.contains("..")) return null
        return normalized
    }

    private fun safeChildFile(baseDir: File, relativePath: String): File? {
        val canonicalBase = baseDir.canonicalFile
        val candidate = File(canonicalBase, relativePath).canonicalFile
        val basePath = canonicalBase.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        return if (candidate.path.startsWith(basePath) || candidate.path == canonicalBase.path) candidate else null
    }

    companion object {
        const val ASSET_ROOT = "writing_packs"
        const val MANIFEST_NAME = "pack.json"
        private const val MAX_ZIP_ENTRIES = 500
        private const val MAX_ZIP_BYTES = 50L * 1024 * 1024
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,48}$")
    }
}
