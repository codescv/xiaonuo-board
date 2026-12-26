package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.data.ArtworkRepository
import dev.xiaonuoboard.app.data.ArtworkSaveCoordinator
import dev.xiaonuoboard.app.data.CanvasMode
import dev.xiaonuoboard.app.data.ColoringPage
import dev.xiaonuoboard.app.data.PageRepository
import dev.xiaonuoboard.app.data.PageSource
import dev.xiaonuoboard.app.data.SaveTickGate
import dev.xiaonuoboard.app.ui.JobTracker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class ArtworkSaveOrderAndDeleteGuardTest {

    private lateinit var tempDir: File
    private lateinit var clock: AtomicLong
    private lateinit var repo: ArtworkRepository

    private val syntheticPage = ColoringPage(
        id = "ai_synthetic_1",
        title = "Synthetic Page",
        linePath = "synthetic_line.png",
        refPath = null,
        source = PageSource.AI,
    )

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("xiaonuo-artwork-save-test").toFile()
        clock = AtomicLong(1_700_000_000_000L)
        repo = ArtworkRepository(tempDir, clock = { clock.incrementAndGet() })
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun deleteWhereRemovesMatchingWorksAndTheirFiles() {
        val legacy = repo.create(syntheticPage.copy(id = "elsa_01"))
        val kept = repo.create(syntheticPage.copy(id = "ai_1700000000000"))
        val imported = repo.create(syntheticPage.copy(id = "imp_1700000000001"))
        for (art in listOf(legacy, kept, imported)) {
            repo.paintFile(art.id).writeBytes(byteArrayOf(1))
            repo.thumbFile(art.id).writeBytes(byteArrayOf(2))
        }

        assertEquals(1, repo.deleteWhere { !PageRepository.isCustomPageId(it.pageId) })
        assertNull(repo.get(legacy.id))
        assertFalse(repo.paintFile(legacy.id).exists())
        assertFalse(repo.thumbFile(legacy.id).exists())
        assertNotNull(repo.get(kept.id))
        assertNotNull(repo.get(imported.id))
        assertTrue(repo.paintFile(kept.id).exists())
        assertEquals(0, repo.deleteWhere { !PageRepository.isCustomPageId(it.pageId) })

        val reloaded = ArtworkRepository(tempDir, clock = { clock.incrementAndGet() })
        assertEquals(setOf(kept.id, imported.id), reloaded.works.value.map { it.id }.toSet())
    }

    @Test
    fun staleEarlierRevisionCannotOverwriteNewerRevision() {
        val art = repo.create(syntheticPage)
        assertNotNull("freshly created artwork must be present in state immediately", repo.get(art.id))

        val rev1 = repo.nextSaveRevision()
        val rev2 = repo.nextSaveRevision()
        assertTrue("revisions must be strictly increasing", rev2 > rev1)

        // Commit rev2 first (simulating a faster exit/export save landing ahead of an earlier snapshot).
        val rev2Committed = repo.saveFiles(
            id = art.id,
            progress = 0.75f,
            revision = rev2,
            writePaint = { it.writeText("paint-rev2") },
            writeThumb = { it.writeText("thumb-rev2") },
        )
        assertTrue(rev2Committed)
        val afterRev2 = repo.get(art.id)!!
        assertEquals(0.75f, afterRev2.progress, 0.0001f)
        assertEquals("paint-rev2", repo.paintFile(art.id).readText())
        assertEquals("thumb-rev2", repo.thumbFile(art.id).readText())

        // Now stale rev1 arrives late: must be rejected without touching files or index.
        var stalePaintWriteCalled = false
        var staleThumbWriteCalled = false
        val rev1Committed = repo.saveFiles(
            id = art.id,
            progress = 0.25f,
            revision = rev1,
            writePaint = { stalePaintWriteCalled = true; it.writeText("paint-rev1-stale") },
            writeThumb = { staleThumbWriteCalled = true; it.writeText("thumb-rev1-stale") },
        )
        assertFalse("stale earlier revision must be skipped", rev1Committed)
        assertFalse("stale save must not write paint file", stalePaintWriteCalled)
        assertFalse("stale save must not write thumb file", staleThumbWriteCalled)

        // Duplicate rev2 must also be rejected.
        val dupCommitted = repo.saveFiles(
            id = art.id,
            progress = 0.10f,
            revision = rev2,
            writePaint = { it.writeText("paint-rev2-dup") },
        )
        assertFalse("duplicate revision must be skipped", dupCommitted)

        // Files and index metadata must still match rev2.
        val reloaded = ArtworkRepository(tempDir)
        val persisted = reloaded.get(art.id)!!
        assertEquals(0.75f, persisted.progress, 0.0001f)
        assertEquals(afterRev2.updatedAt, persisted.updatedAt)
        assertEquals("paint-rev2", repo.paintFile(art.id).readText())
        assertEquals("thumb-rev2", repo.thumbFile(art.id).readText())

        // Newer rev3 commits normally.
        val rev3 = repo.nextSaveRevision()
        assertTrue(
            repo.saveFiles(
                id = art.id,
                progress = 0.95f,
                revision = rev3,
                writePaint = { it.writeText("paint-rev3") },
                writeThumb = { it.writeText("thumb-rev3") },
            ),
        )
        assertEquals(0.95f, repo.get(art.id)!!.progress, 0.0001f)
        assertEquals("paint-rev3", repo.paintFile(art.id).readText())
    }

    @Test
    fun revisionsAreTrackedIndependentlyPerArtwork() {
        val artA = repo.create(syntheticPage)
        val artB = repo.create(syntheticPage)

        val rev1 = repo.nextSaveRevision()
        val rev2 = repo.nextSaveRevision()

        assertTrue(repo.saveFiles(artA.id, progress = 0.5f, revision = rev2, writePaint = { it.writeText("A-2") }))
        assertTrue(repo.saveFiles(artB.id, progress = 0.4f, revision = rev1, writePaint = { it.writeText("B-1") }))
        assertEquals("A-2", repo.paintFile(artA.id).readText())
        assertEquals("B-1", repo.paintFile(artB.id).readText())
    }

    @Test
    fun deletedArtworkIsSkippedByInFlightSaveWithoutResurrectingFiles() {
        val art = repo.create(syntheticPage)
        val rev1 = repo.nextSaveRevision()
        assertTrue(
            repo.saveFiles(
                id = art.id,
                progress = 0.4f,
                revision = rev1,
                writePaint = { it.writeText("initial-paint") },
                writeThumb = { it.writeText("initial-thumb") },
            ),
        )
        assertTrue(repo.paintFile(art.id).exists())
        assertTrue(repo.thumbFile(art.id).exists())

        // User deletes artwork from Gallery while an exit save (rev2) is still in flight.
        repo.delete(art.id)
        assertNull(repo.get(art.id))
        assertFalse(repo.paintFile(art.id).exists())
        assertFalse(repo.thumbFile(art.id).exists())

        var paintWriteInvoked = false
        var thumbWriteInvoked = false
        val rev2 = repo.nextSaveRevision()
        val committed = repo.saveFiles(
            id = art.id,
            progress = 0.9f,
            revision = rev2,
            writePaint = { paintWriteInvoked = true; it.writeText("resurrected-paint") },
            writeThumb = { thumbWriteInvoked = true; it.writeText("resurrected-thumb") },
        )

        assertFalse("in-flight save for deleted artwork must be skipped", committed)
        assertFalse("must not resurrect paint file", paintWriteInvoked)
        assertFalse("must not resurrect thumb file", thumbWriteInvoked)
        assertFalse("paint file must remain absent", repo.paintFile(art.id).exists())
        assertFalse("thumb file must remain absent", repo.thumbFile(art.id).exists())

        // markExported on deleted artwork must also be a no-op.
        repo.markExported(art.id)
        val reloaded = ArtworkRepository(tempDir)
        assertNull("deleted artwork must not reappear in index.json", reloaded.get(art.id))
        assertTrue(reloaded.works.value.isEmpty())
    }

    @Test
    fun coordinatorSerializesPerArtworkConflatesLatestWinsAndRunsFinalExitSave() = runBlocking {
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val coordinator = ArtworkSaveCoordinator(appScope)
            val art = repo.create(syntheticPage)
            val ioJobs = JobTracker()

            val rev1Started = CompletableDeferred<Unit>()
            val allowRev1Finish = CompletableDeferred<Unit>()
            val activeCount = AtomicInteger(0)
            val maxConcurrent = AtomicInteger(0)
            val executedRevs = CopyOnWriteArrayList<Long>()

            fun trackSave(rev: Long, progress: Float, payload: String, block: (suspend () -> Unit)? = null) =
                ioJobs.track(
                    coordinator.enqueue(art.id, rev) {
                        val nowActive = activeCount.incrementAndGet()
                        maxConcurrent.accumulateAndGet(nowActive, ::maxOf)
                        try {
                            executedRevs += rev
                            block?.invoke()
                            repo.saveFiles(
                                id = art.id,
                                progress = progress,
                                revision = rev,
                                writePaint = { it.writeText(payload) },
                                writeThumb = { it.writeText("thumb-$payload") },
                            )
                        } finally {
                            activeCount.decrementAndGet()
                        }
                    },
                )

            val rev1 = repo.nextSaveRevision()
            val rev2 = repo.nextSaveRevision()
            val rev3 = repo.nextSaveRevision()
            val rev4Exit = repo.nextSaveRevision()

            // Start rev1 and hold it mid-flight (simulating slow PNG encode or Main-thread celebration hop).
            val j1 = trackSave(rev1, 0.2f, "snap-1") {
                rev1Started.complete(Unit)
                allowRev1Finish.await()
            }
            rev1Started.await()

            // Enqueue rev2, rev3, and final onDispose rev4Exit while rev1 is still running.
            val j2 = trackSave(rev2, 0.4f, "snap-2")
            val j3 = trackSave(rev3, 0.6f, "snap-3")
            val j4 = trackSave(rev4Exit, 0.92f, "snap-4-exit")

            // Superseded unstarted tasks (rev2, rev3) must complete immediately without stalling JobTracker.
            j2.join()
            j3.join()
            assertTrue("superseded rev2 job must already be completed", j2.isCompleted)
            assertTrue("superseded rev3 job must already be completed", j3.isCompleted)
            assertFalse("final exit save rev4 must still be queued behind rev1", j4.isCompleted)

            // Simulate CanvasScreen onDispose recycling session bitmaps only after ioJobs.joinAll().
            val recycled = CompletableDeferred<String>()
            val recycleJob = appScope.launch {
                ioJobs.joinAll()
                recycled.complete(repo.paintFile(art.id).readText())
            }

            // Release rev1; coordinator must finish rev1 then immediately run rev4Exit on appScope.
            allowRev1Finish.complete(Unit)
            val contentAtRecycle = recycled.await()
            recycleJob.join()
            j1.join()
            j4.join()
            coordinator.awaitIdle(art.id)

            assertEquals("per-artwork saves must never run concurrently", 1, maxConcurrent.get())
            assertEquals("intermediate superseded saves must be skipped", listOf(rev1, rev4Exit), executedRevs)
            assertEquals("final exit snapshot must be persisted before recycle", "snap-4-exit", contentAtRecycle)
            assertEquals("snap-4-exit", repo.paintFile(art.id).readText())
            assertEquals("thumb-snap-4-exit", repo.thumbFile(art.id).readText())
            assertEquals(0.92f, repo.get(art.id)!!.progress, 0.0001f)
            assertFalse("JobTracker must be drained after recycle", ioJobs.active)
        } finally {
            appScope.cancel()
        }
    }

    @Test
    fun coordinatorSurvivesTaskExceptionAndStillCommitsSubsequentExitSave() = runBlocking {
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val coordinator = ArtworkSaveCoordinator(appScope)
            val art = repo.create(syntheticPage)
            val rev1Started = CompletableDeferred<Unit>()
            val allowRev1Fail = CompletableDeferred<Unit>()

            val rev1 = repo.nextSaveRevision()
            val rev2 = repo.nextSaveRevision()

            val j1 = coordinator.enqueue(art.id, rev1) {
                rev1Started.complete(Unit)
                allowRev1Fail.await()
                throw IllegalStateException("simulated transient disk failure")
            }
            rev1Started.await()

            val j2 = coordinator.enqueue(art.id, rev2) {
                repo.saveFiles(
                    id = art.id,
                    progress = 0.88f,
                    revision = rev2,
                    writePaint = { it.writeText("recovered-exit-save") },
                )
            }

            allowRev1Fail.complete(Unit)
            j1.join()
            j2.join()
            coordinator.awaitIdle(art.id)

            assertEquals("recovered-exit-save", repo.paintFile(art.id).readText())
            assertEquals(0.88f, repo.get(art.id)!!.progress, 0.0001f)
        } finally {
            appScope.cancel()
        }
    }

    @Test
    fun coordinatorDropsStalePendingRevisionIfNewerAlreadyQueued() = runBlocking {
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val coordinator = ArtworkSaveCoordinator(appScope)
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            val ran = CopyOnWriteArrayList<Long>()

            val j1 = coordinator.enqueue("art_1", 1L) {
                started.complete(Unit)
                gate.await()
                ran += 1L
            }
            started.await()

            val j3 = coordinator.enqueue("art_1", 3L) { ran += 3L }
            val j2Stale = coordinator.enqueue("art_1", 2L) { ran += 2L }

            assertTrue("stale revision queued behind newer pending revision completes immediately", j2Stale.isCompleted)
            gate.complete(Unit)
            j1.join()
            j3.join()
            assertEquals(listOf(1L, 3L), ran)
        } finally {
            appScope.cancel()
        }
    }

    @Test
    fun saveTickGateSuppressesRedundantDebouncedSaveAfterExportAndPreservesExitSaves() {
        val gate = SaveTickGate()

        // No edits yet -> dispose does not need to save.
        assertFalse(gate.shouldRunDisposeSave(currentTick = 0, isStroking = false))

        // Stroke 1 commits (tick=1), Export PNG immediately saves before the 600ms debounce fires.
        gate.markSnapshotQueued(currentTick = 1)
        assertFalse("600ms debounce for tick 1 must be suppressed after Export", gate.shouldRunDebouncedSave(emittedTick = 1))
        assertFalse("dispose must not duplicate already-queued tick 1", gate.shouldRunDisposeSave(currentTick = 1, isStroking = false))

        // Subsequent stroke (tick=2) must still trigger debounce and dispose saves.
        assertTrue(gate.shouldRunDebouncedSave(emittedTick = 2))
        assertTrue(gate.shouldRunDisposeSave(currentTick = 2, isStroking = false))

        // Once tick=2 is queued and fails, dispose must retry even if no newer tick occurred.
        gate.markSnapshotQueued(currentTick = 2)
        assertFalse(gate.shouldRunDisposeSave(currentTick = 2, isStroking = false))
        gate.markSaveFailed()
        assertTrue("failed save must be retried on dispose", gate.shouldRunDisposeSave(currentTick = 2, isStroking = false))

        // After retry succeeds, dispose is clean again unless user is actively mid-stroke.
        gate.markSaveSucceeded()
        assertFalse(gate.shouldRunDisposeSave(currentTick = 2, isStroking = false))
        assertTrue("mid-stroke exit must still flush final snapshot", gate.shouldRunDisposeSave(currentTick = 2, isStroking = true))
    }

    @Test
    fun singleArtworkStoresColoringAndDrawingLayersIndependently() = runBlocking {
        val art = repo.create(syntheticPage)
        assertEquals(1, art.copyNo)
        assertFalse(art.hasDrawing)
        assertFalse(art.completed)
        assertEquals(art.id, repo.latestFor(syntheticPage.id)?.id)

        // File paths are distinct on the same artwork id.
        val cPaint = repo.paintFile(art.id, CanvasMode.COLORING)
        val cThumb = repo.thumbFile(art.id, CanvasMode.COLORING)
        val dPaint = repo.paintFile(art.id, CanvasMode.DRAWING)
        val dThumb = repo.thumbFile(art.id, CanvasMode.DRAWING)
        assertTrue(cPaint != dPaint)
        assertTrue(cThumb != dThumb)

        // Save coloring first (progress = 0.95f), then drawing (progress = 0f).
        val revColor1 = repo.nextSaveRevision()
        val revDraw1 = repo.nextSaveRevision()
        assertTrue(
            repo.saveFiles(
                id = art.id,
                progress = 0.95f,
                revision = revColor1,
                mode = CanvasMode.COLORING,
                writePaint = { it.writeText("color-1") },
                writeThumb = { it.writeText("color-thumb-1") },
            ),
        )
        assertTrue(
            repo.saveFiles(
                id = art.id,
                progress = 0f,
                revision = revDraw1,
                mode = CanvasMode.DRAWING,
                writePaint = { it.writeText("draw-1") },
                writeThumb = { it.writeText("draw-thumb-1") },
            ),
        )

        val afterDraw = repo.get(art.id)!!
        assertEquals("drawing save must preserve coloring progress", 0.95f, afterDraw.progress, 0.0001f)
        assertTrue("coloring completed flag must stay true after drawing save", afterDraw.completed)
        assertTrue("hasDrawing must be set after drawing save", afterDraw.hasDrawing)
        assertEquals("color-1", cPaint.readText())
        assertEquals("color-thumb-1", cThumb.readText())
        assertEquals("draw-1", dPaint.readText())
        assertEquals("draw-thumb-1", dThumb.readText())
        assertEquals(1, repo.works.value.size)

        // Independent revision guard: newer drawing revision committing first must not block older coloring revision.
        val revColor2 = repo.nextSaveRevision()
        val revDraw2 = repo.nextSaveRevision()
        assertTrue(
            repo.saveFiles(
                id = art.id,
                progress = 0f,
                revision = revDraw2,
                mode = CanvasMode.DRAWING,
                writePaint = { it.writeText("draw-2") },
                writeThumb = { it.writeText("draw-thumb-2") },
            ),
        )
        assertTrue(
            repo.saveFiles(
                id = art.id,
                progress = 0.98f,
                revision = revColor2,
                mode = CanvasMode.COLORING,
                writePaint = { it.writeText("color-2") },
                writeThumb = { it.writeText("color-thumb-2") },
            ),
        )
        val afterBoth = repo.get(art.id)!!
        assertEquals(0.98f, afterBoth.progress, 0.0001f)
        assertTrue("coloring save must preserve hasDrawing", afterBoth.hasDrawing)
        assertEquals("color-2", cPaint.readText())
        assertEquals("draw-2", dPaint.readText())

        // Coordinator uses separate lanes per (artworkId, mode): switching modes never drops unstarted save.
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val coordinator = ArtworkSaveCoordinator(appScope)
            val colorStarted = CompletableDeferred<Unit>()
            val allowColorFinish = CompletableDeferred<Unit>()
            val ran = CopyOnWriteArrayList<String>()

            val revC3 = repo.nextSaveRevision()
            val revD3 = repo.nextSaveRevision()
            val jColor = coordinator.enqueue(art.id, revC3, CanvasMode.COLORING) {
                colorStarted.complete(Unit)
                allowColorFinish.await()
                ran += "color-3"
                repo.saveFiles(art.id, progress = 0.99f, revision = revC3, mode = CanvasMode.COLORING, writePaint = { it.writeText("color-3") })
            }
            colorStarted.await()
            val jDraw = coordinator.enqueue(art.id, revD3, CanvasMode.DRAWING) {
                ran += "draw-3"
                repo.saveFiles(art.id, progress = 0f, revision = revD3, mode = CanvasMode.DRAWING, writePaint = { it.writeText("draw-3") })
            }
            jDraw.join()
            allowColorFinish.complete(Unit)
            jColor.join()
            coordinator.awaitIdle(art.id)

            assertTrue("both mode lanes must run", ran.containsAll(listOf("color-3", "draw-3")))
            assertEquals("color-3", cPaint.readText())
            assertEquals("draw-3", dPaint.readText())
        } finally {
            appScope.cancel()
        }

        // Deleting the single work removes all 4 files.
        repo.delete(art.id)
        assertNull(repo.get(art.id))
        assertFalse(cPaint.exists())
        assertFalse(cThumb.exists())
        assertFalse(dPaint.exists())
        assertFalse(dThumb.exists())

        // deleteWhere also removes all 4 files for matching works.
        val doomed = repo.create(syntheticPage.copy(id = "ai_doomed_1"))
        for (m in CanvasMode.entries) {
            repo.paintFile(doomed.id, m).writeText("p")
            repo.thumbFile(doomed.id, m).writeText("t")
        }
        assertEquals(1, repo.deleteWhere { it.pageId == "ai_doomed_1" })
        for (m in CanvasMode.entries) {
            assertFalse(repo.paintFile(doomed.id, m).exists())
            assertFalse(repo.thumbFile(doomed.id, m).exists())
        }

        // Legacy index.json entries containing "mode" reload cleanly without crashing.
        File(tempDir, "index.json").writeText(
            """{"works":[{"id":"w_legacy_1","pageId":"ai_1","pageTitle":"Legacy","copyNo":1,"createdAt":1,"updatedAt":2,"progress":0.92,"exported":false,"mode":"COLORING"}]}""",
        )
        val reloaded = ArtworkRepository(tempDir)
        val legacy = reloaded.get("w_legacy_1")!!
        assertTrue(legacy.completed)
        assertFalse(legacy.hasDrawing)
    }
}
