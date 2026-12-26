package dev.xiaonuoboard.app.eink

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Bounded, thread-safe ring buffer of diagnostic lines (pure JVM, unit-tested). The oldest entries
 * are overwritten once [capacity] or [maxBytes] is reached. Timestamps come from a MONOTONIC
 * millisecond clock (by default `System.nanoTime()`, which on Android is CLOCK_MONOTONIC — the
 * same clock as `SystemClock.uptimeMillis()` / `MotionEvent.getEventTime()`), plus a parallel
 * wall-clock epoch millisecond array for 10-minute window filtering during feedback export.
 *
 * Storage is preallocated parallel arrays; [log] stays regex-free and allocation-free on hot paths
 * (redaction is performed strictly at export and crash time).
 */
class DiagRingBuffer private constructor(
    val capacity: Int,
    val maxBytes: Int,
    private val clockMs: () -> Long,
    private val wallClockMs: () -> Long,
) {
    constructor(
        capacity: Int = DEFAULT_CAPACITY,
        clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    ) : this(capacity, DEFAULT_MAX_BYTES, clockMs, System::currentTimeMillis)

    init {
        require(capacity > 0)
        require(maxBytes > 0)
    }

    private val lock = Any()
    private val times = LongArray(capacity)
    private val wallTimes = LongArray(capacity)
    private val tags = arrayOfNulls<String>(capacity)
    private val msgs = arrayOfNulls<String>(capacity)
    private val entryBytes = IntArray(capacity)
    /** Index of the next write. */
    private var next = 0
    private var size = 0
    private var total = 0L
    private var heldBytes = 0

    /** Entries currently held (≤ [capacity]). */
    val count: Int get() = synchronized(lock) { size }
    /** Entries ever logged since the last [clear]. */
    val totalLogged: Long get() = synchronized(lock) { total }
    /** Entries overwritten because the buffer hit [capacity] or [maxBytes]. */
    val dropped: Long get() = synchronized(lock) { total - size }
    /** Approximate UTF-8 bytes currently held (≤ [maxBytes]). */
    val byteSize: Int get() = synchronized(lock) { heldBytes }

    fun log(tag: String, msg: String) {
        val tagBytes = utf8ByteLength(tag)
        val rawCost = tagBytes + utf8ByteLength(msg) + ENTRY_OVERHEAD_BYTES
        val storedMsg: String
        val cost: Int
        if (rawCost <= maxBytes) {
            storedMsg = msg
            cost = rawCost
        } else {
            val allowedMsgBytes = (maxBytes - tagBytes - ENTRY_OVERHEAD_BYTES).coerceAtLeast(0)
            storedMsg = truncateUtf8(msg, allowedMsgBytes)
            cost = minOf(maxBytes, tagBytes + utf8ByteLength(storedMsg) + ENTRY_OVERHEAD_BYTES)
        }
        synchronized(lock) {
            if (size == capacity) {
                evictOldestLocked()
            }
            while (size > 0 && heldBytes + cost > maxBytes) {
                evictOldestLocked()
            }
            // Clock reads under the lock: buffer order == timestamp order across threads.
            val t = clockMs()
            val wt = wallClockMs()
            times[next] = t
            wallTimes[next] = wt
            tags[next] = tag
            msgs[next] = storedMsg
            entryBytes[next] = cost
            heldBytes += cost
            next = (next + 1) % capacity
            size++
            total++
        }
    }

    private fun evictOldestLocked() {
        val oldest = (next - size + capacity) % capacity
        heldBytes = (heldBytes - entryBytes[oldest]).coerceAtLeast(0)
        entryBytes[oldest] = 0
        times[oldest] = 0L
        wallTimes[oldest] = 0L
        tags[oldest] = null
        msgs[oldest] = null
        size--
    }

    fun clear() = synchronized(lock) {
        next = 0
        size = 0
        total = 0
        heldBytes = 0
        times.fill(0L)
        wallTimes.fill(0L)
        entryBytes.fill(0)
        tags.fill(null)
        msgs.fill(null)
    }

    data class Entry(val timeMs: Long, val tag: String, val msg: String)

    data class TimedEntry(val timeMs: Long, val wallTimeMs: Long, val tag: String, val msg: String)

    /** Oldest → newest copy of the held entries. */
    fun snapshot(): List<Entry> = synchronized(lock) {
        val start = (next - size + capacity) % capacity
        List(size) { k ->
            val i = (start + k) % capacity
            Entry(times[i], tags[i].orEmpty(), msgs[i].orEmpty())
        }
    }

    /** Oldest → newest copy of entries whose wall-clock timestamp falls within the last [windowMs]. */
    fun snapshotRecent(
        windowMs: Long,
        nowWallMs: Long = wallClockMs(),
    ): List<TimedEntry> = synchronized(lock) {
        val cutoff = nowWallMs - windowMs.coerceAtLeast(0L)
        val start = (next - size + capacity) % capacity
        val out = ArrayList<TimedEntry>(size)
        for (k in 0 until size) {
            val i = (start + k) % capacity
            val wt = wallTimes[i]
            if (wt >= cutoff) {
                out += TimedEntry(times[i], wt, tags[i].orEmpty(), msgs[i].orEmpty())
            }
        }
        out
    }

    /** Oldest → newest copy of the last [limit] held entries (used by crash reporting). */
    fun snapshotTail(limit: Int): List<TimedEntry> = synchronized(lock) {
        if (limit <= 0 || size == 0) return@synchronized emptyList()
        val take = minOf(size, limit)
        val start = (next - take + capacity) % capacity
        List(take) { k ->
            val i = (start + k) % capacity
            TimedEntry(times[i], wallTimes[i], tags[i].orEmpty(), msgs[i].orEmpty())
        }
    }

    /** Plain-text dump: one line per entry, `<monotonic ms> +<delta ms> <TAG> <message>`. */
    fun formatEntries(): String {
        val entries = snapshot()
        val sb = StringBuilder(entries.size * 64 + 64)
        var prev = entries.firstOrNull()?.timeMs ?: 0L
        for (e in entries) {
            sb.append(formatLine(e, e.timeMs - prev)).append('\n')
            prev = e.timeMs
        }
        return sb.toString()
    }

    companion object {
        const val DEFAULT_CAPACITY = 2000
        const val DEFAULT_MAX_BYTES = 256 * 1024
        private const val ENTRY_OVERHEAD_BYTES = 32

        fun create(
            capacity: Int = DEFAULT_CAPACITY,
            maxBytes: Int = DEFAULT_MAX_BYTES,
            clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
            wallClockMs: () -> Long = System::currentTimeMillis,
        ): DiagRingBuffer = DiagRingBuffer(capacity, maxBytes, clockMs, wallClockMs)

        fun formatLine(e: Entry, deltaMs: Long): String =
            String.format(Locale.US, "%10d %+6d %-8s %s", e.timeMs, deltaMs, e.tag, e.msg)

        internal fun utf8ByteLength(s: String): Int {
            var bytes = 0
            var i = 0
            val n = s.length
            while (i < n) {
                val c = s[i].code
                when {
                    c < 0x80 -> bytes += 1
                    c < 0x800 -> bytes += 2
                    c in 0xD800..0xDBFF && i + 1 < n && s[i + 1].code in 0xDC00..0xDFFF -> {
                        bytes += 4
                        i++
                    }
                    else -> bytes += 3
                }
                i++
            }
            return bytes
        }

        private fun truncateUtf8(s: String, maxBytes: Int): String {
            if (maxBytes <= 0 || s.isEmpty()) return ""
            var bytes = 0
            var i = 0
            val n = s.length
            while (i < n) {
                val c = s[i].code
                val charUnits: Int
                val charBytes: Int
                if (c < 0x80) {
                    charUnits = 1; charBytes = 1
                } else if (c < 0x800) {
                    charUnits = 1; charBytes = 2
                } else if (c in 0xD800..0xDBFF && i + 1 < n && s[i + 1].code in 0xDC00..0xDFFF) {
                    charUnits = 2; charBytes = 4
                } else {
                    charUnits = 1; charBytes = 3
                }
                if (bytes + charBytes > maxBytes) break
                bytes += charBytes
                i += charUnits
            }
            return s.substring(0, i)
        }
    }
}

/**
 * App-wide diagnostic log (Settings → 「导出诊断日志」 / Agent Feedback). Records lifecycle
 * transitions and one summary line per stroke / refresh / fill / save — NEVER one line per move
 * point — so it is cheap to keep always on. Callers on hot paths use the lambda overload so
 * nothing is formatted when disabled.
 */
object DiagLog {
    private val buffer = DiagRingBuffer()
    /** Last-known key/value state for the export header (canvas size, view size, raw drawing…). */
    private val state = ConcurrentHashMap<String, String>()

    @Volatile var enabled: Boolean = true

    // Tags (≤ 8 chars, aligned in the dump).
    const val ONYX = "ONYX"
    const val TOUCH = "TOUCH"
    const val RAW = "RAW"
    const val STROKE = "STROKE"
    const val DRAW = "DRAW"
    const val FILL = "FILL"
    const val SAVE = "SAVE"
    const val CANVAS = "CANVAS"
    const val AI = "AI"
    const val UPDATE = "UPDATE"
    const val APP = "APP"
    const val FEEDBACK = "FEEDBACK"

    val count: Int get() = buffer.count
    val dropped: Long get() = buffer.dropped
    val capacity: Int get() = buffer.capacity
    val byteSize: Int get() = buffer.byteSize

    /**
     * Optional live mirror of every accepted line, e.g. logcat in debug builds (see
     * `DiagLogcatMirror`). `null` in release builds and JVM tests. Invoked on the logging thread
     * right after the ring-buffer write, so it must be cheap, must not throw and must not log
     * through [DiagLog] itself.
     */
    @Volatile var mirror: ((tag: String, msg: String) -> Unit)? = null

    fun log(tag: String, msg: String) {
        if (!enabled) return
        buffer.log(tag, msg)
        mirror?.invoke(tag, msg)
    }

    inline fun log(tag: String, msg: () -> String) {
        if (enabled) log(tag, msg())
    }

    fun setState(key: String, value: String) { state[key] = value }

    fun stateSnapshot(): Map<String, String> = state.toSortedMap()

    fun clear() {
        buffer.clear()
    }

    fun formatEntries(): String = buffer.formatEntries()

    fun snapshotRecent(
        windowMs: Long = 600_000L,
        nowWallMs: Long = System.currentTimeMillis(),
    ): List<DiagRingBuffer.TimedEntry> = buffer.snapshotRecent(windowMs, nowWallMs)

    fun snapshotTail(limit: Int = 40): List<DiagRingBuffer.TimedEntry> = buffer.snapshotTail(limit)

    internal fun ringBuffer(): DiagRingBuffer = buffer

    /** Monotonic ms on the same clock as the entries. */
    fun nowMs(): Long = System.nanoTime() / 1_000_000L

    /** `1.234` style ms from a nanoTime delta (for per-call CPU timings). */
    fun ms(nanos: Long): String = String.format(Locale.US, "%.2f", nanos / 1_000_000.0)
}
