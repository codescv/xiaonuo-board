package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.data.CharacterRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicLong

class CharacterRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun importPersistsOldestFirstAndReloads() {
        val dir = tmp.newFolder("chars")
        val now = AtomicLong(1_000L)
        val repo = CharacterRepository(dir, clock = { now.getAndAdd(100L) })

        val first = repo.addWith("  Elsa  ") { it.writeBytes(byteArrayOf(1, 2, 3)) }
        val second = repo.addWith("Anna") { it.writeBytes(byteArrayOf(4, 5, 6)) }

        assertEquals("Elsa", first.name)
        assertEquals(listOf(first.id, second.id), repo.characters.value.map { it.id })
        assertTrue(repo.imageFile(first.id).exists())
        assertTrue(repo.imageFile(second.id).exists())
        assertEquals(second, repo.find(second.id))

        val reloaded = CharacterRepository(dir, clock = { now.get() })
        assertEquals(listOf(first, second), reloaded.characters.value)
        assertEquals(first, reloaded.find(first.id))
        assertNull(reloaded.find("missing"))
    }

    @Test
    fun namesAreUniqueCaseInsensitiveAndBlankRejected() {
        val dir = tmp.newFolder("chars_unique")
        val repo = CharacterRepository(dir, clock = { 2_000L })

        val elsa = repo.addWith("Elsa") { it.writeBytes(byteArrayOf(1)) }
        assertFalse(repo.isNameAvailable("   "))
        assertFalse(repo.isNameAvailable("elsa"))
        assertFalse(repo.isNameAvailable("  ELSA  "))
        assertTrue(repo.isNameAvailable("ELSA", excludeId = elsa.id))
        assertTrue(repo.isNameAvailable("Bluey"))

        try {
            repo.addWith("   ") { it.writeBytes(byteArrayOf(2)) }
            fail("expected IllegalArgumentException for blank name")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        try {
            repo.addWith(" elsa ") { it.writeBytes(byteArrayOf(2)) }
            fail("expected IllegalArgumentException for duplicate name")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        assertEquals(1, repo.characters.value.size)
    }

    @Test
    fun renameAndDeletePersist() {
        val dir = tmp.newFolder("chars_edit")
        val now = AtomicLong(3_000L)
        val repo = CharacterRepository(dir, clock = { now.getAndAdd(10L) })

        val a = repo.addWith("bluey") { it.writeBytes(byteArrayOf(1)) }
        val b = repo.addWith("Bingo") { it.writeBytes(byteArrayOf(2)) }

        assertTrue(repo.rename(a.id, "  Bluey  "))
        assertEquals("Bluey", repo.find(a.id)?.name)
        assertFalse(repo.rename(a.id, "bingo"))
        assertFalse(repo.rename(a.id, "   "))
        assertFalse(repo.rename("no-such-id", "Muffin"))

        repo.delete(b.id)
        assertFalse(repo.imageFile(b.id).exists())

        val reloaded = CharacterRepository(dir, clock = { now.get() })
        assertEquals(listOf(a.id), reloaded.characters.value.map { it.id })
        assertEquals("Bluey", reloaded.find(a.id)?.name)
        assertNull(reloaded.find(b.id))
    }

    @Test
    fun missingImageFileIsDroppedOnLoad() {
        val dir = tmp.newFolder("chars_missing")
        val now = AtomicLong(4_000L)
        val repo = CharacterRepository(dir, clock = { now.getAndAdd(10L) })

        val kept = repo.addWith("Anpanman") { it.writeBytes(byteArrayOf(7)) }
        val orphaned = repo.addWith("Baikinman") { it.writeBytes(byteArrayOf(8)) }
        assertTrue(repo.imageFile(orphaned.id).delete())

        val reloaded = CharacterRepository(dir, clock = { now.get() })
        assertEquals(listOf(kept.id), reloaded.characters.value.map { it.id })
        assertNotNull(reloaded.find(kept.id))
        assertNull(reloaded.find(orphaned.id))
    }

    @Test
    fun uniqueNameAppendsACounterWhenTaken() {
        val repo = CharacterRepository(tmp.newFolder("chars_names"), clock = { 5_000L })
        assertEquals("Elsa", repo.uniqueName("  Elsa "))
        repo.addWith("Elsa") { it.writeBytes(byteArrayOf(1)) }
        assertEquals("elsa 2", repo.uniqueName("elsa"))
        repo.addWith("Elsa 2") { it.writeBytes(byteArrayOf(2)) }
        assertEquals("Elsa 3", repo.uniqueName("Elsa"))
        assertEquals("1", repo.uniqueName("   "))
    }
}
