package com.chesssnap.recognition

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * The board's four corners as the trained model places them, and how sure it is.
 *
 * A prediction is a seed for the geometry, not a Board Read: the grid is still refined and checked the
 * classical way before a Scan becomes one (ADR-0019).
 */
internal data class CornerPrediction(val quad: BoardQuad, val confidence: Confidence) {

    /** Whether the model is sure enough that its corners are worth refining before the classical search. */
    val isSure: Boolean get() = confidence.value >= CornerModel.SURE_FROM
}

/** What the Recogniser asks for a photo's board corners: the trained model, or a test's fixed answer. */
internal fun interface CornerFinder {

    /** The corners [image] (BGR) shows, and how sure the finder is of them. */
    fun find(image: Mat): CornerPrediction
}

/**
 * The Recogniser's corner model: four board corners from a photo, learned from perspective warps of the
 * fixture photographs (ADR-0019).
 *
 * The model is trained and exported by `tools/corner-model/train.py` with PyTorch/torchvision and no
 * third-party chess artwork or AGPL weights. It is consulted before the classical detector and only
 * proposes an outline; [BoardGeometry.refineOutline] is what turns that outline into a grid the app
 * believes, so a model that is wrong about a photo costs the fallback rather than a wrong read.
 *
 * Preprocessing is the training pipeline's, exactly: the photo as RGB, PIL's bilinear resize to
 * [INPUT] square, scaled to `[0, 1]`, channels-first. The output is eight corner coordinates as
 * fractions of the photo, then the confidence the model gives them.
 */
internal class CornerModel(model: ByteArray) : CornerFinder, AutoCloseable {

    private val session: OrtSession = OrtEnvironment.getEnvironment().let { environment ->
        OrtSession.SessionOptions().use { options ->
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            environment.createSession(model, options)
        }
    }

    private val inputName: String = session.inputNames.single()

    /** The corners [image] (BGR) shows, and the model's confidence in them. */
    override fun find(image: Mat): CornerPrediction {
        // A phone photo can be much larger than the model's input. Resize it down first, the way the
        // training pipeline does, so the full-size RGB copy and pixel array stay a few megabytes rather
        // than a high-resolution photo's worth.
        val photo = if (maxOf(image.width(), image.height()) > PHOTO_SOURCE) {
            val scale = PHOTO_SOURCE.toDouble() / maxOf(image.width(), image.height())
            Mat().also {
                Imgproc.resize(
                    image,
                    it,
                    Size((image.width() * scale).toInt().toDouble(), (image.height() * scale).toInt().toDouble()),
                    0.0,
                    0.0,
                    Imgproc.INTER_AREA,
                )
            }
        } else {
            image
        }
        val rgb = rgbOf(photo)
        val resized = PilResize.bilinear(rgb, INPUT, INPUT)
        try {
            val pixels = ByteArray(INPUT * INPUT * CHANNELS)
            resized.get(0, 0, pixels)
            val batch = FloatBuffer.allocate(CHANNELS * INPUT * INPUT)
            for (channel in 0 until CHANNELS) {
                for (index in 0 until INPUT * INPUT) {
                    batch.put((pixels[index * CHANNELS + channel].toInt() and 0xFF) / 255f)
                }
            }
            batch.rewind()

            val input = OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(),
                batch,
                longArrayOf(1L, CHANNELS.toLong(), INPUT.toLong(), INPUT.toLong()),
            )
            try {
                val result = session.run(mapOf(inputName to input))
                try {
                    @Suppress("UNCHECKED_CAST")
                    val prediction = (result[0].value as Array<FloatArray>).single()
                    require(prediction.size == COORDS + 1) {
                        "the corner model answers ${prediction.size} values, not ${COORDS + 1}"
                    }
                    fun point(index: Int): PhotoPoint = PhotoPoint(
                        x = prediction[index * 2].coerceIn(0f, 1f),
                        y = prediction[index * 2 + 1].coerceIn(0f, 1f),
                    )
                    return CornerPrediction(
                        quad = BoardQuad(
                            topLeft = point(0),
                            topRight = point(1),
                            bottomRight = point(2),
                            bottomLeft = point(3),
                        ),
                        confidence = Confidence(prediction[COORDS].coerceIn(0f, 1f)),
                    )
                } finally {
                    result.close()
                }
            } finally {
                input.close()
            }
        } finally {
            resized.release()
            rgb.release()
            if (photo !== image) photo.release()
        }
    }

    override fun close() {
        session.close()
    }

    internal companion object {
        /** The model's input side, in pixels: what `tools/corner-model/train.py` trains on. */
        const val INPUT = 128

        /** The largest side the photo is area-resized to before the model's RGB conversion. */
        const val PHOTO_SOURCE = 512

        /**
         * How sure the model must be before its corners are refined instead of the classical search run.
         *
         * Measured on the model's own generated warps: a board's prediction carries about 0.51 and a
         * photograph with no board in it about 0.00003, so the floor sits between them with a wide
         * margin either side (ADR-0019). The outline is still checked as a grid before it is read, so
         * this is a cheap first refusal rather than the only guard.
         */
        const val SURE_FROM = 0.45f

        private const val CHANNELS = 3
        private const val COORDS = 8
    }
}
