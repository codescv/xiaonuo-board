package dev.xiaonuoboard.app.data

import android.util.Log
import dev.xiaonuoboard.app.eink.DiagLog
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Debug-build live mirror of [DiagLog] into logcat: `adb logcat -s XiaonuoDiag`.
 *
 * The ring buffer holds raw lines that are only redacted at export / crash time, so every mirrored
 * line goes through [DiagnosticLogRedactor] first. Redaction and the logcat write run on one
 * daemon thread (order preserved), keeping regex work off the stylus / UI threads; the monotonic
 * capture time is prefixed because the logcat timestamp is the slightly later write time.
 * Never installed in release builds.
 */
object DiagLogcatMirror {
    const val LOGCAT_TAG = "XiaonuoDiag"

    private val worker: Executor by lazy {
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "xiaonuo-diag-logcat").apply { isDaemon = true }
        }
    }

    fun install() {
        DiagLog.mirror = { tag, msg ->
            val atMs = DiagLog.nowMs()
            worker.execute { Log.i(LOGCAT_TAG, format(atMs, tag, msg)) }
        }
    }

    /** `<monotonic ms> <TAG> <redacted message>`; pure, unit-tested on the JVM. */
    internal fun format(atMs: Long, tag: String, msg: String): String =
        "$atMs $tag ${DiagnosticLogRedactor.redact(msg)}"
}
