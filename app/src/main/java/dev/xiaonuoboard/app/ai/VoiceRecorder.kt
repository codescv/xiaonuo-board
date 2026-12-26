package dev.xiaonuoboard.app.ai

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import dev.xiaonuoboard.app.eink.DiagLog
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.abs

/** Pure 16-bit PCM helpers (JVM-tested). */
object WavEncoder {
    /** Wraps 16-bit little-endian PCM in a RIFF/WAVE container. */
    fun wrap(pcm: ByteArray, sampleRate: Int, channels: Int = 1): ByteArray {
        val bitsPerSample = 16
        val blockAlign = channels * bitsPerSample / 8
        val buf = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + pcm.size)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * blockAlign)
        buf.putShort(blockAlign.toShort())
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(pcm.size)
        buf.put(pcm)
        return buf.array()
    }

    /** Largest absolute sample (0..32768) of 16-bit little-endian PCM. */
    fun peak(pcm: ByteArray): Int {
        var max = 0
        var i = 0
        while (i + 1 < pcm.size) {
            val sample = (pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)
            val a = abs(sample)
            if (a > max) max = a
            i += 2
        }
        return max
    }
}

/** One finished recording: WAV bytes for the understanding model plus its length and loudness. */
class VoiceClip(val wav: ByteArray, val millis: Long, val peak: Int) {
    /** Long and loud enough to contain a spoken request. */
    val isUsable: Boolean get() = millis >= VoiceRecorder.MIN_MILLIS && peak >= VoiceRecorder.SILENCE_PEAK
}

/**
 * Microphone capture for spoken picture requests: 16 kHz mono 16-bit PCM read on a worker thread
 * and returned as WAV (accepted by every Gemini endpoint). Needs RECORD_AUDIO; call from the main thread.
 */
class VoiceRecorder {
    @Volatile private var recording = false
    private var record: AudioRecord? = null
    private var worker: Thread? = null
    private val pcm = ByteArrayOutputStream()

    val isRecording: Boolean get() = recording

    /** Starts capturing; false when the microphone cannot be opened. */
    @SuppressLint("MissingPermission") // The caller checks RECORD_AUDIO first.
    fun start(): Boolean {
        if (recording) return true
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) {
            DiagLog.log(DiagLog.AI) { "voice start_err reason=min_buffer value=$minBuf" }
            return false
        }
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, SAMPLE_RATE),
            )
        } catch (e: Exception) {
            DiagLog.log(DiagLog.AI) { "voice start_err reason=${e.javaClass.simpleName}" }
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            DiagLog.log(DiagLog.AI) { "voice start_err reason=uninitialized" }
            return false
        }
        val started = runCatching { rec.startRecording() }.isSuccess && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING
        if (!started) {
            runCatching { rec.stop() }
            rec.release()
            DiagLog.log(DiagLog.AI) { "voice start_err reason=not_recording" }
            return false
        }
        synchronized(pcm) { pcm.reset() }
        record = rec
        recording = true
        worker = thread(name = "voice-recorder") {
            val buf = ByteArray(minBuf)
            while (recording) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) break
                synchronized(pcm) { if (pcm.size() < MAX_BYTES) pcm.write(buf, 0, n) }
            }
        }
        DiagLog.log(DiagLog.AI) { "voice start rate=$SAMPLE_RATE buf=$minBuf" }
        return true
    }

    /** Stops capturing and returns the clip, or null when nothing was being recorded. */
    fun stop(): VoiceClip? {
        val rec = record ?: return null
        recording = false
        record = null
        runCatching { rec.stop() }
        runCatching { worker?.join(1_000) }
        worker = null
        rec.release()
        val data = synchronized(pcm) { pcm.toByteArray().also { pcm.reset() } }
        val millis = data.size * 1000L / (SAMPLE_RATE * 2)
        val peak = WavEncoder.peak(data)
        DiagLog.log(DiagLog.AI) { "voice stop ms=$millis peak=$peak bytes=${data.size}" }
        return VoiceClip(WavEncoder.wrap(data, SAMPLE_RATE), millis, peak)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val MAX_MILLIS = 20_000L
        const val MAX_BYTES = 20 * SAMPLE_RATE * 2
        const val MIN_MILLIS = 400L
        /** Peak below this (of 32768) is treated as silence. */
        const val SILENCE_PEAK = 300
    }
}
