package org.sounddoctor.domain

import kotlin.math.*

const val RATE = 16000
const val SIZE = 1024
const val BANDS = 48
const val VERSION = "SD-Mel 1.1"

enum class Kind(val label: String, val highPass: Double, val lowPass: Double) {
    FAN("Fan", 20.0, 7500.0), PUMP("Water pump", 25.0, 7500.0),
    MOTOR("Electric motor", 20.0, 7700.0), OTHER("Other", 20.0, 7500.0)
}

data class Measurement(
    val values: Map<String, Double>,
    val peaks: List<Double>,
    val bands: DoubleArray,
    val spectrum: DoubleArray,
    val wave: DoubleArray,
    val mel: List<DoubleArray>,
    val cepstra: List<DoubleArray>
)

fun db(amplitude: Double) = 20 * log10(amplitude.coerceAtLeast(1e-7))

object Acoustics {
    private val hann = DoubleArray(SIZE) { .5 - .5 * cos(2 * PI * it / (SIZE - 1)) }
    private val melPoints = DoubleArray(BANDS + 2) {
        700 * ((1 + RATE / 1400.0).pow(it.toDouble() / (BANDS + 1)) - 1)
    }
    private val dct = Array(13) { k ->
        DoubleArray(BANDS) { i -> cos(PI * (i + .5) * k / BANDS) * sqrt((if (k == 0) 1.0 else 2.0) / BANDS) }
    }

    // Iterative radix-2 FFT, real input. Return positive-frequency power bins.
    fun power(x: DoubleArray, start: Int = 0): DoubleArray {
        val re = DoubleArray(SIZE)
        val im = DoubleArray(SIZE)
        for (i in 0 until SIZE) re[Integer.reverse(i) ushr 22] = x[start + i] * hann[i]
        var width = 2
        while (width <= SIZE) {
            val c = cos(-2 * PI / width)
            val s = sin(-2 * PI / width)
            for (base in 0 until SIZE step width) {
                var u = 1.0
                var v = 0.0
                for (a in base until base + width / 2) {
                    val b = a + width / 2
                    val r = u * re[b] - v * im[b]
                    val j = u * im[b] + v * re[b]
                    re[b] = re[a] - r
                    im[b] = im[a] - j
                    re[a] += r
                    im[a] += j
                    val tmp = u * c - v * s
                    v = u * s + v * c
                    u = tmp
                }
            }
            width *= 2
        }
        return DoubleArray(SIZE / 2 + 1) { re[it] * re[it] + im[it] * im[it] }
    }

    fun melEnergy(p: DoubleArray) = DoubleArray(BANDS) { b ->
        val l = melPoints[b]
        val m = melPoints[b + 1]
        val r = melPoints[b + 2]
        var e = 0.0
        for (i in ceil(l * SIZE / RATE).toInt()..(r * SIZE / RATE).toInt()) {
            val f = i.toDouble() * RATE / SIZE
            e += p[i] * min((f - l) / (m - l), (r - f) / (r - m)).coerceAtLeast(0.0)
        }
        e
    }

    fun analyze(pcm: DoubleArray, kind: Kind): Measurement {
        require(pcm.size in RATE * 10..RATE * 31) { "Use 10–30 seconds of continuous sound." }
        require(pcm.all { it.isFinite() }) { "Corrupt audio samples." }
        val clip = pcm.count { abs(it) >= .998 }.toDouble() / pcm.size
        require(clip < .001) { "Clipping detected. Record from farther away." }
        val mean = pcm.average()
        val x = DoubleArray(pcm.size) { pcm[it] - mean }
        val rms = sqrt(x.sumOf { it * it } / x.size)
        require(db(rms) >= -55) { "Too quiet. Check microphone access and try again." }
        val peak = x.maxOf { abs(it) }
        val crest = peak / rms
        val kurtosis = x.sumOf { it.pow(4) } / x.size / rms.pow(4)
        val zcr = (1 until x.size).count { (x[it] >= 0) != (x[it - 1] >= 0) }.toDouble() / (x.size - 1)
        val wave = DoubleArray(480) { pcm[pcm.size / 2 - 240 + it] }
        val envelope = DoubleArray(x.size / 800) { k ->
            var e = 0.0
            for (i in k * 800 until (k + 1) * 800) e += x[i] * x[i]
            sqrt(e / 800)
        }
        val floor = db(envelope.sorted()[envelope.size / 10])
        require(floor >= -65) { "Too many quiet intervals. Use a continuous recording." }
        // Filter only a copy. File playback and input level always refer to original samples.
        val hp = exp(-2 * PI * kind.highPass / RATE)
        val lp = exp(-2 * PI * kind.lowPass / RATE)
        var prev = 0.0
        var high = 0.0
        var low = 0.0
        for (i in x.indices) {
            val v = x[i] / peak
            high = hp * (high + v - prev)
            prev = v
            low = lp * low + (1 - lp) * high
            x[i] = low
        }
        val spectrum = DoubleArray(SIZE / 2 + 1)
        val bands = DoubleArray(BANDS)
        val mel = mutableListOf<DoubleArray>()
        val cepstra = mutableListOf<DoubleArray>()
        val last = DoubleArray(spectrum.size)
        var flux = 0.0
        var frames = 0
        for (start in 0..x.size - SIZE step SIZE / 2) {
            val p = power(x, start)
            val total = p.sum().coerceAtLeast(1e-14)
            var diff = 0.0
            for (i in p.indices) {
                spectrum[i] += p[i]
                val amp = sqrt(p[i] / total)
                diff += (amp - last[i]).pow(2)
                last[i] = amp
            }
            if (frames++ > 0) flux += sqrt(diff)
            val energy = melEnergy(p)
            val logs = DoubleArray(BANDS) { i ->
                bands[i] += energy[i]
                ln(energy[i] + 1e-10)
            }
            mel.add(logs)
            cepstra.add(DoubleArray(13) { k -> logs.indices.sumOf { logs[it] * dct[k][it] } })
        }
        val total = spectrum.sum()
        val bandSum = bands.sum()
        require(total > 0 && bandSum > 0) { "No usable frequencies." }
        for (i in spectrum.indices) spectrum[i] /= total
        for (i in bands.indices) bands[i] /= bandSum
        val entropy = -spectrum.sumOf { it * ln(it + 1e-16) } / ln(spectrum.size.toDouble())
        require(entropy < .96) { "Broadband sound dominates. Reduce competing noise and retry." }
        val hz = RATE.toDouble() / SIZE
        val center = spectrum.indices.sumOf { it * hz * spectrum[it] }
        val width = sqrt(spectrum.indices.sumOf { (it * hz - center).pow(2) * spectrum[it] })
        var cdf = 0.0
        val roll = spectrum.indices.first { cdf += spectrum[it]; cdf >= .85 } * hz
        val bins = (1 until spectrum.lastIndex).filter { spectrum[it] > spectrum[it - 1] && spectrum[it] >= spectrum[it + 1] }
            .sortedByDescending { spectrum[it] }.take(6)
        require(bins.isNotEmpty()) { "No resolvable peaks." }
        val dominant = bins.first()
        val lag = (SIZE.toDouble() / dominant).roundToInt()
        val ac = (lag until x.size).sumOf { x[it] * x[it - lag] } / x.sumOf { it * it }
        val harmonic = spectrum.indices.filter { i ->
            i >= dominant && abs(i - (i.toDouble() / dominant).roundToInt() * dominant) <= 1
        }.sumOf { spectrum[it] }
        val quality = (100 - 20 * (clip / .001) - 30 * ((-30 - db(rms)) / 25).coerceIn(0.0, 1.0)
            - 40 * entropy.pow(4)).roundToInt()
        val metrics = linkedMapOf("Quality" to quality.toDouble(), "Seconds" to pcm.size.toDouble() / RATE,
            "RMS dBFS" to db(rms), "Low level dBFS" to floor, "Clipped fraction" to clip, "Peak Hz" to dominant * hz,
            "Centroid Hz" to center, "Bandwidth Hz" to width, "Roll-off Hz" to roll, "Entropy" to entropy,
            "Flux" to flux / (frames - 1), "Zero crossings" to zcr, "Crest factor" to crest,
            "Kurtosis" to kurtosis, "Period correlation" to ac, "Harmonic share" to harmonic,
            "Envelope range dB" to db(envelope.max()) - floor)
        return Measurement(metrics, bins.map { it * hz }, bands, spectrum, wave, mel, cepstra)
    }
}
