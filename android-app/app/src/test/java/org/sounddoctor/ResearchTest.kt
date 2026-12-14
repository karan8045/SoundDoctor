package org.sounddoctor

import org.junit.Test
import org.junit.Assume.assumeTrue
import org.sounddoctor.domain.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Optional local audit of the exact app engine on unseen DCASE units. */
class ResearchTest {
    @Test fun heldOutUnit() {
        val root = File("../../datasets/raw")
        assumeTrue(File(root, "pump").isDirectory && File(root, "fan").isDirectory)
        val rows = mutableListOf("kind,condition,label,clip,quality,distance,state")
        for (family in listOf("pump", "fan")) {
            val kind = Kind.valueOf(family.uppercase())
            val clips = File(root, family).listFiles()!!.filter { "_id_06_" in it.name && it.extension == "wav" }.sorted()
            val refFile = clips.first { it.name.startsWith("normal") }
            fun read(f: File): DoubleArray {
                val bytes = f.readBytes()
                require(bytes.size == 320044 && String(bytes, 36, 4) == "data")
                val b = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN)
                return DoubleArray(RATE * 10) { b.short / 32768.0 }
            }
            val reference = Acoustics.analyze(read(refFile), kind)
            val examples = clips.filter { it.name.startsWith("normal") }.drop(1).take(4)
            val cut = limits(examples.map { compare(Acoustics.analyze(read(it), kind).bands, reference.bands).distance })
            val random = java.util.Random(72)
            for (clip in clips - refFile - examples) {
                val x = read(clip)
                val level = sqrt(x.sumOf { it * it } / x.size)
                val noise = DoubleArray(x.size) { (x[it] + random.nextGaussian() * level / sqrt(10.0)).coerceIn(-1.0, 1.0) }
                val quiet = DoubleArray(x.size) { x[it] * .25 }
                for ((condition, samples) in listOf("original" to x, "10dB_noise" to noise, "quarter_gain" to quiet)) {
                    val prefix = "$family,$condition,${clip.name.substringBefore('_')},${clip.nameWithoutExtension}"
                    try {
                        val m = Acoustics.analyze(samples, kind)
                        val d = compare(m.bands, reference.bands).distance
                        rows.add("$prefix,${m.values["Quality"]},$d,${finding(kind, d, cut)}")
                    } catch (_: IllegalArgumentException) { rows.add("$prefix,,,REJECTED") }
                }
            }
        }
        File("build/personal-audit.csv").writeText(rows.joinToString("\n") + "\n")
    }
}
