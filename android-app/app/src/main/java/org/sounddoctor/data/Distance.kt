package org.sounddoctor.data

import ai.onnxruntime.*
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.sounddoctor.domain.*
import java.nio.FloatBuffer
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Distance @Inject constructor(@ApplicationContext private val context: Context) {
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private val session by lazy {
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(1)
            env.createSession(context.assets.open("distance.onnx").use { it.readBytes() }, options)
        }
    }

    private fun tensor(a: DoubleArray) = OnnxTensor.createTensor(env,
        FloatBuffer.wrap(FloatArray(a.size) { a[it].toFloat() }), longArrayOf(a.size.toLong()))

    fun between(a: DoubleArray, b: DoubleArray): Double {
        require(a.size == BANDS && b.size == BANDS)
        return try {
            tensor(a).use { scan ->
                tensor(b).use { ref ->
                    session.run(mapOf("scan" to scan, "reference" to ref)).use {
                        (it[0].value as Float).toDouble().coerceIn(0.0, 1.0)
                    }
                }
            }
        } catch (_: OrtException) { compare(a, b).distance }
        catch (_: LinkageError) { compare(a, b).distance }
    }
}
