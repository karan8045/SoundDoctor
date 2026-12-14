package org.sounddoctor

import org.junit.Assert.*
import org.junit.Test
import org.sounddoctor.domain.*
import kotlin.math.*

class AcousticsTest {
    private fun tone(freq: Double, level: Double = .4) =
        DoubleArray(RATE * 10) { level * sin(2 * PI * freq * it / RATE) }

    @Test fun calibratedTone() {
        val m = Acoustics.analyze(tone(500.0), Kind.FAN)
        assertEquals(500.0, m.peaks.first(), .01)
        assertEquals(db(.4 / sqrt(2.0)), m.values.getValue("RMS dBFS"), .01)
        assertEquals(1.0, m.bands.sum(), 1e-8)
        assertEquals(13, m.cepstra.first().size)
        assertTrue(m.values.values.all { it.isFinite() })
        assertTrue(m.values.getValue("Period correlation") > .99)
    }

    @Test fun gainInvariantAndFrequencySensitive() {
        val a = Acoustics.analyze(tone(250.0), Kind.MOTOR)
        val b = Acoustics.analyze(tone(250.0, .2), Kind.MOTOR)
        val c = Acoustics.analyze(tone(1200.0), Kind.MOTOR)
        assertEquals(0.0, compare(a.bands, b.bands).distance, 1e-6)
        assertTrue(compare(a.bands, c.bands).distance > .9)
    }

    @Test fun rejectsBadInput() {
        val random = java.util.Random(42)
        listOf(DoubleArray(RATE * 10), DoubleArray(1), tone(500.0, 1.0),
            DoubleArray(RATE * 10) { random.nextGaussian() * .1 },
            tone(100.0).apply { this[0] = Double.NaN }).forEach {
            assertThrows(IllegalArgumentException::class.java) { Acoustics.analyze(it, Kind.PUMP) }
        }
    }

    @Test fun missingAndRepeated() {
        assertEquals(Finding.MISSING, finding(Kind.FAN, null, null))
        assertEquals(Finding.UNSUPPORTED, finding(Kind.OTHER, .1, null))
        assertEquals(Finding.REPEAT, finding(Kind.PUMP, .5, limits(List(4) { .05 }), listOf(.4, .5)))
        assertTrue(shifted(List(5) { .05 } + List(3) { .2 }))
    }
}
