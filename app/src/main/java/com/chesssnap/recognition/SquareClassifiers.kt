package com.chesssnap.recognition

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import java.nio.FloatBuffer
import org.opencv.core.Mat

/**
 * One ONNX classifier run over square crops: the session, the published preprocessing, and a softmax.
 *
 * Both classifiers the Recogniser adopted take a batch of RGB crops and answer with one row of logits
 * each (ADR-0010). Preprocessing is the spike's, unchanged: each crop resized with PIL's bilinear
 * filter ([PilResize]) to the classifier's input, scaled to `[0, 1]`, then ImageNet mean/std, then
 * channels-first. Getting any of that wrong moves every label, so it lives in one place and is fed by
 * one crop source.
 */
internal class OnnxClassifier(model: ByteArray, private val inputSize: Int) : AutoCloseable {

    private val session: OrtSession = OrtEnvironment.getEnvironment().let { environment ->
        OrtSession.SessionOptions().use { options ->
            // Reading happens on the phone, with no accelerator assumed and no network anywhere.
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            environment.createSession(model, options)
        }
    }

    private val inputName: String = session.inputNames.single()

    /** The softmax probabilities of [crops], one row per crop, in the order they were given. */
    fun probabilities(crops: List<Mat>): List<FloatArray> {
        if (crops.isEmpty()) return emptyList()

        val batch = FloatBuffer.allocate(crops.size * CHANNELS * inputSize * inputSize)
        for (crop in crops) {
            val resized = PilResize.bilinear(crop, inputSize, inputSize)
            try {
                val pixels = ByteArray(inputSize * inputSize * CHANNELS)
                resized.get(0, 0, pixels)
                // Channels-first, ImageNet-normalised: (pixel/255 - mean) / std, channel by channel.
                for (channel in 0 until CHANNELS) {
                    for (index in 0 until inputSize * inputSize) {
                        val value = (pixels[index * CHANNELS + channel].toInt() and 0xFF) / 255f
                        batch.put((value - MEAN[channel]) / DEVIATION[channel])
                    }
                }
            } finally {
                resized.release()
            }
        }
        batch.rewind()

        val input = OnnxTensor.createTensor(
            OrtEnvironment.getEnvironment(),
            batch,
            longArrayOf(crops.size.toLong(), CHANNELS.toLong(), inputSize.toLong(), inputSize.toLong()),
        )
        try {
            val result = session.run(mapOf(inputName to input))
            try {
                @Suppress("UNCHECKED_CAST")
                val logits = result[0].value as Array<FloatArray>
                return logits.map { row -> softmax(row) }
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

    /** The logits as probabilities: a square read with certainty is a 1, a guess a share of a 1. */
    private fun softmax(logits: FloatArray): FloatArray {
        val highest = logits.max()
        val exponentiated = FloatArray(logits.size) { kotlin.math.exp((logits[it] - highest).toDouble()).toFloat() }
        val total = exponentiated.sum()
        return FloatArray(logits.size) { exponentiated[it] / total }
    }

    private companion object {
        const val CHANNELS = 3

        /** ImageNet's per-channel mean and standard deviation, as both published pipelines use them. */
        val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        val DEVIATION = floatArrayOf(0.229f, 0.224f, 0.225f)
    }
}

/**
 * The adopted piece classifier: zochess's DINOv2-small model, as the int8 ONNX file the spike measured
 * (ADR-0010). It labels a crop with one of the twelve pieces — never with "empty", which is the
 * occupancy stage's job.
 */
internal class PieceClassifier(model: ByteArray) : AutoCloseable {

    private val classifier = OnnxClassifier(model, INPUT)

    /** What each of [crops] most looks like, and how sure the classifier is, in the order given. */
    fun read(crops: List<Mat>): List<Classified> = classifier.probabilities(crops).map { probabilities ->
        val index = probabilities.indices.maxBy { probabilities[it] }
        Classified(piece = LABELS[index], probability = probabilities[index])
    }

    override fun close() = classifier.close()

    private companion object {
        const val INPUT = 224

        /**
         * The model's twelve outputs, in the order it publishes them: four colours of pawn, knight,
         * bishop, rook, queen and king for White, then the same for Black. Reordering these silently
         * relabels every piece on every board, so [PieceClassifierTest] pins each one.
         */
        val LABELS = listOf(
            Piece(Color.WHITE, PieceType.PAWN),
            Piece(Color.WHITE, PieceType.KNIGHT),
            Piece(Color.WHITE, PieceType.BISHOP),
            Piece(Color.WHITE, PieceType.ROOK),
            Piece(Color.WHITE, PieceType.QUEEN),
            Piece(Color.WHITE, PieceType.KING),
            Piece(Color.BLACK, PieceType.PAWN),
            Piece(Color.BLACK, PieceType.KNIGHT),
            Piece(Color.BLACK, PieceType.BISHOP),
            Piece(Color.BLACK, PieceType.ROOK),
            Piece(Color.BLACK, PieceType.QUEEN),
            Piece(Color.BLACK, PieceType.KING),
        )
    }
}

/**
 * chesscog's MIT occupancy classifier, exported to ONNX for the device (ADR-0010): is there a piece on
 * this square at all? The spike measured with it, and zochess's own detector is AGPL and cannot ship.
 */
internal class OccupancyClassifier(model: ByteArray) : AutoCloseable {

    private val classifier = OnnxClassifier(model, INPUT)

    /** The probability each of [crops] has a piece on it, in the order they were given. */
    fun occupiedProbabilities(crops: List<Mat>): FloatArray =
        classifier.probabilities(crops).map { probabilities -> probabilities[OCCUPIED] }.toFloatArray()

    override fun close() = classifier.close()

    private companion object {
        const val INPUT = 100

        /** The model's two outputs: `["empty", "occupied"]`. */
        const val OCCUPIED = 1
    }
}

/** One crop's reading: the piece the classifier chose and the probability it gave that choice. */
internal data class Classified(val piece: Piece, val probability: Float)
