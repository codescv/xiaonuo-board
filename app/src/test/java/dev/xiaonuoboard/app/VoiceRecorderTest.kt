package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.ai.VoiceClip
import dev.xiaonuoboard.app.ai.VoiceRecorder
import dev.xiaonuoboard.app.ai.WavEncoder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VoiceRecorderTest {

    private fun pcm(vararg samples: Int): ByteArray {
        val buf = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { buf.putShort(it.toShort()) }
        return buf.array()
    }

    @Test
    fun wavHeaderDescribesMono16BitPcm() {
        val data = pcm(0, 1000, -1000, 32767)
        val wav = WavEncoder.wrap(data, sampleRate = 16_000)
        assertEquals(44 + data.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        val h = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + data.size, h.getInt(4))
        assertEquals(16, h.getInt(16))
        assertEquals(1, h.getShort(20).toInt())
        assertEquals(1, h.getShort(22).toInt())
        assertEquals(16_000, h.getInt(24))
        assertEquals(32_000, h.getInt(28))
        assertEquals(2, h.getShort(32).toInt())
        assertEquals(16, h.getShort(34).toInt())
        assertEquals(data.size, h.getInt(40))
        assertArrayEquals(data, wav.copyOfRange(44, wav.size))
    }

    @Test
    fun peakIsTheLargestAbsoluteSample() {
        assertEquals(0, WavEncoder.peak(ByteArray(0)))
        assertEquals(0, WavEncoder.peak(pcm(0, 0, 0)))
        assertEquals(1200, WavEncoder.peak(pcm(10, -1200, 300)))
        assertEquals(32768, WavEncoder.peak(pcm(-32768, 5)))
        assertEquals(7, WavEncoder.peak(pcm(7) + byteArrayOf(0x7F)))
    }

    @Test
    fun clipsThatAreTooShortOrSilentAreNotUsable() {
        val wav = ByteArray(44)
        assertTrue(VoiceClip(wav, millis = 1_500, peak = 4_000).isUsable)
        assertFalse(VoiceClip(wav, millis = VoiceRecorder.MIN_MILLIS - 1, peak = 4_000).isUsable)
        assertFalse(VoiceClip(wav, millis = 1_500, peak = VoiceRecorder.SILENCE_PEAK - 1).isUsable)
    }
}
