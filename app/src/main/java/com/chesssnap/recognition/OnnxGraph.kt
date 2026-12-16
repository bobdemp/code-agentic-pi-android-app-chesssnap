package com.chesssnap.recognition

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.nio.FloatBuffer

/**
 * One of the Recogniser's committed ONNX graphs: a single float input, and the answers it gives when run.
 *
 * The corner model and the piece detector are both one graph with one input tensor, so the session, the
 * input's name and shape, and the tensor that feeds it are one piece of code rather than two copies that can
 * drift apart. Both are read on the phone, with no accelerator assumed and no network anywhere (ADR-0003),
 * which is why the graph is built with ONNX Runtime's own CPU optimisations and nothing else.
 */
internal class OnnxGraph(model: ByteArray) : AutoCloseable {

    private val environment: OrtEnvironment = OrtEnvironment.getEnvironment()

    private val session: OrtSession = environment.let { environment ->
        OrtSession.SessionOptions().use { options ->
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            environment.createSession(model, options)
        }
    }

    private val inputName: String = session.inputNames.single()

    /** The input's shape as the graph itself states it, batch first. */
    val inputShape: LongArray = (session.inputInfo.getValue(inputName).info as TensorInfo).shape

    /**
     * [pixels] as the graph's input, run once, with [read] answering what the result holds.
     *
     * The input and the result are native memory, released as soon as the read is done: a Scan that leaked
     * either would take the app down within a few photos.
     */
    fun <T> run(pixels: FloatArray, read: (OrtSession.Result) -> T): T {
        val input = OnnxTensor.createTensor(environment, FloatBuffer.wrap(pixels), inputShape)
        try {
            val result = session.run(mapOf(inputName to input))
            try {
                return read(result)
            } finally {
                result.close()
            }
        } finally {
            input.close()
        }
    }

    override fun close() {
        session.close()
    }
}
