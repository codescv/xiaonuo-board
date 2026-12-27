package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.writing.SimpleSvgRenderer
import dev.xiaonuoboard.app.writing.WritingCardProgress
import dev.xiaonuoboard.app.writing.WritingFeedbackKind
import dev.xiaonuoboard.app.writing.WritingGlyphs
import dev.xiaonuoboard.app.writing.WritingGrader
import dev.xiaonuoboard.app.writing.WritingPackManifest
import dev.xiaonuoboard.app.writing.WritingPackRepository
import dev.xiaonuoboard.app.writing.WritingProgressRepository
import dev.xiaonuoboard.app.writing.WritingTargetMap
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WritingFeatureTest {

    private lateinit var tempDir: File
    private val assetsRoot: File = listOf("src/main/assets", "app/src/main/assets")
        .map { File(it) }
        .firstOrNull { File(it, "writing_packs/en_alphabet/pack.json").exists() }
        ?: error("assets/writing_packs/en_alphabet/pack.json not found")

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("xiaonuo-writing-test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun glyphsCoverAll26UpperAll26LowerAndDigits0To9() {
        for (ch in 'A'..'Z') {
            val g = WritingGlyphs.get(ch)
            assertNotNull("missing uppercase glyph $ch", g)
            assertTrue("glyph $ch must have strokes", g!!.strokes.isNotEmpty())
            assertTrue("glyph $ch advance > 0", g.advance > 20f)
            assertTrue("glyph $ch uniform samples", g.strokes.first().sampleUniform(10f).size >= 2)
        }
        for (ch in 'a'..'z') {
            val g = WritingGlyphs.get(ch)
            assertNotNull("missing lowercase glyph $ch", g)
            assertTrue("glyph $ch must have strokes", g!!.strokes.isNotEmpty())
        }
        for (ch in '0'..'9') {
            val g = WritingGlyphs.get(ch)
            assertNotNull("missing digit glyph $ch", g)
            assertTrue("glyph $ch must have strokes", g!!.strokes.isNotEmpty())
        }
    }

    @Test
    fun builtInEnglishAlphabetPackHasAll26CardsWithValidSvgAndPngAssets() {
        val packDir = File(assetsRoot, "writing_packs/en_alphabet")
        val json = Json { ignoreUnknownKeys = true }
        val manifest = json.decodeFromString(WritingPackManifest.serializer(), File(packDir, "pack.json").readText())

        assertEquals("en_alphabet", manifest.id)
        assertEquals(26, manifest.cards.size)

        val expectedIds = ('a'..'z').map { it.toString() }
        assertEquals(expectedIds, manifest.cards.map { it.id })

        for (card in manifest.cards) {
            assertTrue("card ${card.id} must have svgAsset", card.hasVector)
            assertTrue("card ${card.id} must have pngAsset", card.hasPng)
            assertTrue("card ${card.id} must have non-blank word", card.word.isNotBlank())

            val svgFile = File(packDir, card.svgAsset!!)
            assertTrue("missing SVG ${svgFile.path}", svgFile.isFile)
            val parsed = SimpleSvgRenderer.parse(svgFile.readText())
            assertTrue("SVG ${card.id} must parse into drawable shapes", parsed.shapes.size >= 3)
            assertTrue("SVG ${card.id} viewWidth > 0", parsed.viewWidth > 0f)

            val pngFile = File(packDir, card.pngAsset!!)
            assertTrue("missing PNG ${pngFile.path}", pngFile.isFile)
            val bytes = pngFile.readBytes()
            assertTrue("PNG ${card.id} non-empty", bytes.size > 1000)
            // Verify PNG magic signature
            assertEquals(0x89.toByte(), bytes[0])
            assertEquals('P'.code.toByte(), bytes[1])
            assertEquals('N'.code.toByte(), bytes[2])
            assertEquals('G'.code.toByte(), bytes[3])
        }
    }

    @Test
    fun packRepositoryLoadsBuiltInAndImportsExternalZipAndBlocksZipSlip() {
        val packRoot = File(assetsRoot, "writing_packs")
        val repo = WritingPackRepository(
            externalDir = File(tempDir, "ext_packs"),
            assetList = { path ->
                val dir = File(assetsRoot, path)
                dir.listFiles()?.map { it.name }.orEmpty()
            },
            assetOpen = { path -> File(assetsRoot, path).inputStream() },
        )
        assertTrue(packRoot.isDirectory)
        assertEquals(1, repo.packs.value.size)
        val builtIn = repo.findPack("en_alphabet")!!
        assertTrue(builtIn.builtIn)
        assertTrue(builtIn.supportsBothFormats)
        assertEquals(26, builtIn.cards.size)

        // Import a valid external Number pack zip
        val validZip = buildZip(
            "numbers_pack/pack.json" to """
                {"id":"numbers_0_9","title":"数字 0-9","kind":"NUMBER","guideType":"PLAIN","cards":[
                  {"id":"1","upper":"1","word":"One","subtitle":"数字 1","svgAsset":"svg/1.svg"}
                ]}
            """.trimIndent(),
            "numbers_pack/svg/1.svg" to """<svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="30" fill="#E52421"/></svg>""",
        )
        val imported = repo.importPackZip(ByteArrayInputStream(validZip))
        assertEquals("numbers_0_9", imported.id)
        assertFalse(imported.builtIn)
        assertEquals(2, repo.packs.value.size)
        assertNotNull(repo.readTextAsset(imported, "svg/1.svg"))

        // Zip Slip traversal must be rejected
        val evilZip = buildZip(
            "../escape.txt" to "pwned",
            "pack.json" to """{"id":"evil","title":"Evil","cards":[{"id":"x","upper":"X"}]}""",
        )
        try {
            repo.importPackZip(ByteArrayInputStream(evilZip))
            fail("expected Zip Slip attack to throw")
        } catch (_: Exception) {
            // expected
        }
        assertNull(repo.findPack("evil"))
        assertFalse(File(tempDir, "escape.txt").exists())

        // Built-in pack cannot be deleted; external pack can be deleted.
        assertFalse(repo.deleteExternalPack("en_alphabet"))
        assertTrue(repo.deleteExternalPack("numbers_0_9"))
        assertEquals(1, repo.packs.value.size)
    }

    @Test
    fun graderDistinguishesEmptyPerfectPartialMessyAndFreeWriteBonus() {
        val w = 1200
        val h = 1600
        val target = WritingTargetMap(w, h, scaleDiv = 2)
        val glyphA = WritingGlyphs.get('A')!!
        val scale = 1.6f
        val strokeW = 34f
        // Place 4 traceable 'A' slots across row 1
        val origins = listOf(80f, 340f, 600f, 860f)
        for (ox in origins) {
            target.addGlyphSlot(glyphA, ox, 600f, scale, strokeW, isDemo = false)
        }
        // Add a free-writing box on row 3 right side
        target.markRect(740f, 1200f, 1140f, 1500f, WritingTargetMap.ZONE_FREE, overwrite = true)

        // 1. Empty canvas
        val emptyGrade = WritingGrader.grade(IntArray(w * h), target)
        assertTrue(emptyGrade.empty)
        assertEquals(0, emptyGrade.score)
        assertEquals(WritingFeedbackKind.EMPTY, emptyGrade.feedback)

        // Helper to paint along a glyph's exact strokes
        fun paintGlyph(pixels: IntArray, ox: Float, oy: Float, radius: Int, strokes: List<WritingGlyphs.GlyphStroke>) {
            val ink = 0xFF111111.toInt()
            for (s in strokes) {
                for (pt in s.sampleUniform(2.5f)) {
                    val cx = (ox + pt.x * scale).toInt()
                    val cy = (oy + pt.y * scale).toInt()
                    for (dy in -radius..radius) {
                        val py = cy + dy
                        if (py !in 0 until h) continue
                        for (dx in -radius..radius) {
                            val px = cx + dx
                            if (px in 0 until w && dx * dx + dy * dy <= radius * radius) {
                                pixels[py * w + px] = ink
                            }
                        }
                    }
                }
            }
        }

        // 2. Perfect tracing of all 4 A's -> high score (>= 92) and 3 stars!
        val perfectPixels = IntArray(w * h)
        for (ox in origins) paintGlyph(perfectPixels, ox, 600f, radius = 9, glyphA.strokes)
        val perfect = WritingGrader.grade(perfectPixels, target)
        assertFalse(perfect.empty)
        assertTrue("perfect trace should score >= 92, got ${perfect.score}", perfect.score >= 92)
        assertEquals(3, perfect.stars)
        assertEquals(4, perfect.attemptedSlots)
        assertTrue("perfect neatness >= 90, got ${perfect.neatnessPct}", perfect.neatnessPct >= 90)
        assertTrue("perfect coverage >= 90, got ${perfect.coveragePct}", perfect.coveragePct >= 90)

        // 3. Neat tracing of only 1 letter -> encouraging score lower than full sheet
        val partialPixels = IntArray(w * h)
        paintGlyph(partialPixels, origins[0], 600f, radius = 9, glyphA.strokes)
        val partial = WritingGrader.grade(partialPixels, target)
        assertEquals(1, partial.attemptedSlots)
        assertTrue("partial neat trace should be encouraging (70..90), got ${partial.score}", partial.score in 70..90)
        assertTrue("full sheet must outscore single letter", perfect.score > partial.score)

        // 4. Giant messy scribble across the entire practice sheet -> penalized (< 55, 1 star)
        val messyPixels = IntArray(w * h)
        for (y in 520 until 920) {
            for (x in 40 until 1160) {
                messyPixels[y * w + x] = 0xFFE52421.toInt()
            }
        }
        val messy = WritingGrader.grade(messyPixels, target)
        assertTrue("messy scribble must score <= 55, got ${messy.score}", messy.score <= 55)
        assertEquals(1, messy.stars)

        // 5. Free-writing zone bonus: strokes in ZONE_FREE never penalize neatness and grant bonus!
        val withFree = partialPixels.copyOf()
        paintGlyph(withFree, 820f, 1260f, radius = 8, glyphA.strokes)
        val bonusGrade = WritingGrader.grade(withFree, target)
        assertTrue("free-write zone must be detected", bonusGrade.practicedFreeWrite)
        assertTrue("free-write bonus must raise score (${bonusGrade.score} vs ${partial.score})", bonusGrade.score >= partial.score + 3)
        assertEquals("free-write strokes must not reduce neatness", partial.neatnessPct, bonusGrade.neatnessPct)
    }

    @Test
    fun progressRepositoryPersistsBestScoreAndReloads() {
        val clock = AtomicLong(1_700_000_000_000L)
        val dir = File(tempDir, "progress")
        val repo = WritingProgressRepository(dir, clock = { clock.incrementAndGet() })

        val r1 = repo.recordGrade("en_alphabet", "a", score = 82, stars = 2)
        assertEquals(82, r1.bestScore)
        assertEquals(2, r1.stars)

        // Lower subsequent score preserves higher bestScore
        val r2 = repo.recordGrade("en_alphabet", "a", score = 70, stars = 2)
        assertEquals(82, r2.bestScore)
        assertEquals(70, r2.lastScore)

        // Higher score updates bestScore & stars
        val r3 = repo.recordGrade("en_alphabet", "a", score = 96, stars = 3)
        assertEquals(96, r3.bestScore)
        assertEquals(3, r3.stars)

        val reloaded = WritingProgressRepository(dir)
        val persisted = reloaded.get("en_alphabet", "a")!!
        assertEquals(96, persisted.bestScore)
        assertEquals(3, persisted.stars)
        assertEquals(WritingCardProgress.progressKey("en_alphabet", "a"), persisted.key)
    }

    private fun buildZip(vararg entries: Pair<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
