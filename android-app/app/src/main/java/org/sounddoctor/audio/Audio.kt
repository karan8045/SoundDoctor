package org.sounddoctor.audio

import android.annotation.SuppressLint
import android.media.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.sounddoctor.domain.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

data class Live(val seconds: Double, val level: Double, val clipped: Boolean, val wave: DoubleArray, val spectrum: DoubleArray)

fun wav(file: File, samples: ShortArray) {
    val data = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    data.put("RIFF".toByteArray()).putInt(data.capacity() - 8).put("WAVEfmt ".toByteArray())
        .putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2)
        .putShort(2).putShort(16).put("data".toByteArray()).putInt(samples.size * 2)
    data.asShortBuffer().put(samples)
    file.writeBytes(data.array())
}

@SuppressLint("MissingPermission")
suspend fun record(file: File, seconds: Int, update: (Live) -> Unit): DoubleArray {
    require(seconds in listOf(10, 15, 30))
    val channel = AudioFormat.CHANNEL_IN_MONO
    val format = AudioFormat.ENCODING_PCM_16BIT
    val minBuffer = AudioRecord.getMinBufferSize(RATE, channel, format)
    require(minBuffer > 0) { "This microphone does not support 16 kHz audio." }
    val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, channel, format, max(8192, minBuffer * 2))
    val samples = ShortArray(seconds * RATE)
    try {
        check(mic.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable." }
        mic.startRecording()
        var count = 0
        var clipped = false
        while (count < samples.size) {
            currentCoroutineContext().ensureActive()
            val n = mic.read(samples, count, min(SIZE, samples.size - count))
            check(n > 0) { "Microphone stopped. Please retry." }
            count += n
            if (count >= SIZE) {
                val frame = DoubleArray(SIZE) { samples[count - SIZE + it] / 32768.0 }
                clipped = clipped || frame.any { abs(it) >= .998 }
                update(Live(count.toDouble() / RATE, db(sqrt(frame.sumOf { it * it } / SIZE)), clipped,
                    frame, Acoustics.power(frame)))
            }
        }
    } finally {
        try { if (mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) mic.stop() }
        finally { mic.release() }
    }
    currentCoroutineContext().ensureActive()
    wav(file, samples)
    return DoubleArray(samples.size) { samples[it] / 32768.0 }
}

// Windowed sinc resampler with low-pass filtering before decimation.
fun resample(x: DoubleArray, rate: Int): DoubleArray {
    require(rate in 8000..96000)
    if (rate == RATE) return x
    val ratio = rate.toDouble() / RATE
    val cutoff = .94 / max(1.0, ratio)
    val span = ceil(12 / cutoff).toInt()
    val phases = Array(512) { phase ->
        DoubleArray(2 * span + 1) { j ->
            val t = j - span - phase / 512.0
            (if (abs(t) < 1e-9) cutoff else sin(PI * t * cutoff) / (PI * t)) *
                (.5 + .5 * cos(PI * t / span))
        }.also { val sum = it.sum(); for (j in it.indices) it[j] /= sum }
    }
    return DoubleArray((x.size / ratio).roundToInt()) { i ->
        val pos = i * ratio
        val base = pos.toInt()
        val kernel = phases[((pos - base) * 512).toInt()]
        var value = 0.0
        for (j in kernel.indices) value += x[(base + j - span).coerceIn(x.indices)] * kernel[j]
        value
    }
}

suspend fun decode(file: File): DoubleArray {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.path)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: error("No supported audio track.")
        extractor.selectTrack(track)
        val input = extractor.getTrackFormat(track)
        val mime = input.getString(MediaFormat.KEY_MIME)!!
        require(mime in setOf("audio/raw", "audio/mpeg", "audio/mp4a-latm", "audio/flac", "audio/opus", "audio/vorbis")) {
            "Choose WAV, MP3, AAC, FLAC, Opus or Vorbis audio."
        }
        val codec = MediaCodec.createDecoderByType(mime)
        try {
            codec.configure(input, null, null, 0)
            codec.start()
            var rate = input.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = input.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            val info = MediaCodec.BufferInfo()
            val pcm = FloatArray(96000 * 31)
            var count = 0
            var clipped = 0
            var done = false
            val deadline = System.nanoTime() + 35000000000L
            while (true) {
                currentCoroutineContext().ensureActive()
                require(System.nanoTime() < deadline) { "Audio decoder timed out." }
                if (!done) {
                    val index = codec.dequeueInputBuffer(5000)
                    if (index >= 0) {
                        val bytes = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
                        done = bytes < 0
                        codec.queueInputBuffer(index, 0, max(bytes, 0), max(0L, extractor.sampleTime),
                            if (done) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if (!done) extractor.advance()
                    }
                }
                val index = codec.dequeueOutputBuffer(info, 5000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val out = codec.outputFormat
                    val newRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    require(count == 0 || rate == newRate)
                    rate = newRate
                    channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = out.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else if (index >= 0) {
                    require(rate in 8000..96000 && channels in 1..8 && encoding in listOf(2, 4)) { "Unsupported PCM format." }
                    val buffer = codec.getOutputBuffer(index)!!.order(ByteOrder.LITTLE_ENDIAN)
                    while (buffer.remaining() >= channels * (if (encoding == 4) 4 else 2)) {
                        require(count < rate * 31) { "Choose a clip up to 30 seconds." }
                        var sample = 0f
                        var saturated = false
                        repeat(channels) {
                            val value = if (encoding == 4) buffer.float else buffer.short / 32768f
                            require(value.isFinite() && abs(value) <= 1.01f)
                            if (abs(value) >= .998) saturated = true
                            sample += value
                        }
                        if (saturated) clipped++
                        pcm[count++] = sample / channels
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            require(count >= rate * 10 && count <= rate * 30 + rate / 5) { "Choose a 10–30 second clip." }
            require(clipped < count * .001) { "Input clipped. Choose a different recording." }
            return resample(DoubleArray(count) { pcm[it].toDouble() }, rate)
        } finally { codec.release() }
    } finally { extractor.release() }
}
