package org.sounddoctor

import org.junit.Assert.*
import org.junit.Test
import org.sounddoctor.audio.resample
import org.sounddoctor.audio.wav
import org.sounddoctor.domain.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

class AudioTest {
    @Test fun inputRateAndAliasing() {
        val native = DoubleArray(48000) { sin(2 * PI * 1000 * it / 48000) }
        val out = resample(native, 48000)
        assertEquals(RATE, out.size)
        assertEquals(1000.0, Acoustics.power(out).withIndex().maxBy { it.value }.index * RATE.toDouble() / SIZE, .1)
        val tooHigh = resample(DoubleArray(48000) { sin(2 * PI * 12000 * it / 48000) }, 48000)
        assertTrue(tooHigh.drop(100).dropLast(100).maxOf { abs(it) } < .005)
    }

    @Test fun pcmWavContainer() {
        val f = File.createTempFile("sounddoctor", ".wav")
        try {
            wav(f, shortArrayOf(10, -4, 200))
            val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(RATE, b.getInt(24))
            assertEquals(6, b.getInt(40))
            assertEquals(-4, b.getShort(46).toInt())
        } finally { f.delete() }
    }

    @Test fun driftAndBoundaryRules() {
        val cut = limits(List(4) { .08 })
        assertNull(limits(List(3) { .08 }))
        assertNull(limits(List(4) { .68 }))
        assertEquals(Finding.MISSING, finding(Kind.FAN, .9, null))
        assertEquals(Finding.NORMAL, finding(Kind.FAN, .39, limits(List(4) { .40 })))
        assertEquals(Finding.NORMAL, finding(Kind.FAN, .149, cut))
        assertEquals(Finding.MINOR, finding(Kind.MOTOR, .15, cut))
        assertEquals(Finding.SIGNIFICANT, finding(Kind.PUMP, .35, cut))
        assertFalse(shifted(List(9) { .12 }))
        assertEquals(listOf(1.0, 1.5, 2.0, 3.0), movingMean(listOf(1.0, 2.0, 3.0, 4.0)))
    }
}
