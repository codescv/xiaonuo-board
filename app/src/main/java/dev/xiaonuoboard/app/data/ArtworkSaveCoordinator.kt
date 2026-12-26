package dev.xiaonuoboard.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Serializes artwork save tasks per artwork ID with latest-wins conflation.
 *
 * At most one save task executes at a time per artwork ID, preventing out-of-order overwrites and
 * avoiding concurrent multi-MB bitmap spikes. If newer snapshots arrive while a save is running,
 * only the highest-revision unstarted snapshot is kept; superseded unstarted tasks are dropped
 * immediately and their returned [Job] completes so callers (e.g., `JobTracker.joinAll()` before
 * recycling session bitmaps) never hang.
 *
 * Tasks execute on [scope] (typically `AppContainer.appScope`), so final `onDispose` saves outlive
 * `CanvasScreen` and run to completion even after navigation pops.
 */
class ArtworkSaveCoordinator(
    private val scope: CoroutineScope,
) {
    private class PendingTask(
        val revision: Long,
        val done: CompletableDeferred<Unit>,
        val block: suspend () -> Unit,
    )

    private class Lane {
        var running: Boolean = false
        var pending: PendingTask? = null
        val idleWaiters = ArrayList<CompletableDeferred<Unit>>()
    }

    private val lock = Any()
    private val lanes = HashMap<String, Lane>()

    private fun laneKey(artworkId: String, mode: CanvasMode) = "$artworkId:${mode.name}"

    /**
     * Enqueues a save task for ([artworkId], [mode]) with monotonic [revision].
     *
     * Returns a [Job] that completes when this task finishes executing OR is superseded by a newer
     * revision before starting (in which case [block] is never invoked). Coloring and drawing layers
     * use separate lanes so switching modes never drops an unstarted save of the previous layer.
     */
    fun enqueue(
        artworkId: String,
        revision: Long,
        mode: CanvasMode = CanvasMode.COLORING,
        block: suspend () -> Unit,
    ): Job {
        val key = laneKey(artworkId, mode)
        val done = CompletableDeferred<Unit>()
        var superseded: CompletableDeferred<Unit>? = null
        var laneToStart: Lane? = null

        synchronized(lock) {
            val lane = lanes.getOrPut(key) { Lane() }
            val existing = lane.pending
            if (existing != null && revision <= existing.revision) {
                done.complete(Unit)
                return done
            }
            superseded = existing?.done
            lane.pending = PendingTask(revision, done, block)
            if (!lane.running) {
                lane.running = true
                laneToStart = lane
            }
        }

        // Complete superseded handle outside the lock so continuations never re-enter under lock.
        superseded?.complete(Unit)

        laneToStart?.let { lane ->
            try {
                val worker = scope.launch { drain(key, lane) }
                // Covers launching onto an already-canceled scope where the coroutine body never runs.
                worker.invokeOnCompletion { cleanupLane(key, lane) }
            } catch (t: Throwable) {
                cleanupLane(key, lane)
                throw t
            }
        }
        return done
    }

    /**
     * Suspends until all currently running and pending saves for [artworkId] finish.
     * Pass [mode] to wait for a single layer, or `null` to wait for both coloring and drawing.
     */
    suspend fun awaitIdle(artworkId: String, mode: CanvasMode? = null) {
        if (mode != null) {
            awaitLane(laneKey(artworkId, mode))
        } else {
            for (m in CanvasMode.entries) {
                awaitLane(laneKey(artworkId, m))
            }
        }
    }

    private suspend fun awaitLane(key: String) {
        val waiter = synchronized(lock) {
            val lane = lanes[key] ?: return
            if (!lane.running && lane.pending == null) return
            CompletableDeferred<Unit>().also { lane.idleWaiters += it }
        }
        waiter.await()
    }

    private suspend fun drain(key: String, lane: Lane) {
        try {
            while (true) {
                var idleWaiters: List<CompletableDeferred<Unit>> = emptyList()
                val task = synchronized(lock) {
                    val next = lane.pending
                    if (next != null) {
                        lane.pending = null
                        next
                    } else {
                        lane.running = false
                        idleWaiters = lane.idleWaiters.toList()
                        lane.idleWaiters.clear()
                        if (lanes[key] === lane) lanes.remove(key)
                        null
                    }
                }
                if (task == null) {
                    idleWaiters.forEach { it.complete(Unit) }
                    return
                }
                try {
                    task.block()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    // Caller logs its own failure; keep the lane alive for subsequent snapshots.
                } finally {
                    task.done.complete(Unit)
                }
            }
        } finally {
            cleanupLane(key, lane)
        }
    }

    private fun cleanupLane(key: String, lane: Lane) {
        var abandonedPending: CompletableDeferred<Unit>? = null
        var idleWaiters: List<CompletableDeferred<Unit>> = emptyList()
        synchronized(lock) {
            if (!lane.running) return
            lane.running = false
            abandonedPending = lane.pending?.done
            lane.pending = null
            idleWaiters = lane.idleWaiters.toList()
            lane.idleWaiters.clear()
            if (lanes[key] === lane) lanes.remove(key)
        }
        abandonedPending?.complete(Unit)
        idleWaiters.forEach { it.complete(Unit) }
    }
}

/**
 * Tracks committed edit ticks vs. the last tick already handed off to a save so an explicit save
 * (e.g., Export PNG) suppresses a redundant 600 ms debounced autosave for the same tick, while
 * subsequent edits, mid-stroke exits, or retries after a failed save still persist cleanly.
 */
internal class SaveTickGate {
    private var lastSavedTick: Int = 0
    private val lastSaveFailed = AtomicBoolean(false)

    fun markSnapshotQueued(currentTick: Int) {
        if (currentTick > lastSavedTick) lastSavedTick = currentTick
    }

    fun markSaveSucceeded() {
        lastSaveFailed.set(false)
    }

    fun markSaveFailed() {
        lastSaveFailed.set(true)
    }

    fun shouldRunDebouncedSave(emittedTick: Int): Boolean =
        emittedTick > lastSavedTick

    fun shouldRunDisposeSave(currentTick: Int, isStroking: Boolean): Boolean =
        currentTick > lastSavedTick || lastSaveFailed.get() || isStroking
}
