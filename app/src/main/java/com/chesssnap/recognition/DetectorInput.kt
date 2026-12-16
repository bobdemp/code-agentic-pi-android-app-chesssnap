package com.chesssnap.recognition

import org.opencv.core.Mat

/**
 * The photo as the piece detector's one input tensor: what the detector was trained to look at.
 *
 * The detector sees the decoded Scan itself, not the warped board (the Outline stays the geometry's job),
 * so its input is the whole photo: resized to the graph's own input side with PIL's bilinear filter, scaled
 * to `[0, 1]`, normalised channel by channel with ImageNet's mean and deviation, and laid out channels
 * first. That is the order the project's other two models are fed in, and the order the training pipeline
 * resizes and normalises in, because a swapped channel or a softmax-style scaling moves every score without
 * any test of the board's geometry seeing it.
 *
 * The resize is [PilResize] rather than OpenCV's for the reason the classifiers use it: the training
 * pipeline resizes with PIL, and a lookalike filter that widens or narrows the triangle changes what the
 * detector sees. The graph's input is square and the photo usually is not, so the resize stretches the photo
 * to the input's shape — no letterboxing — which is exactly what the training pipeline does with every
 * photograph it learned from. The photo itself is bounded before it gets here: a Scan is kept at no more
 * than `Photos.MAX_SIDE` on its longest side, so the full-size RGB copy this makes is a few megabytes rather
 * than a camera's full resolution.
 */
internal object DetectorInput {

    /** [image] (BGR) as the [width]×[height] channel-first, ImageNet-normalised tensor the graph reads. */
    fun tensor(image: Mat, width: Int, height: Int): FloatArray {
        require(width > 0 && height > 0) { "a detector input is at least one pixel, was ${width}×$height" }
        val rgb = rgbOf(image)
        try {
            val resized = PilResize.bilinear(rgb, width, height)
            try {
                val pixels = ByteArray(width * height * CHANNELS)
                resized.get(0, 0, pixels)
                val tensor = FloatArray(CHANNELS * width * height)
                val plane = width * height
                for (channel in 0 until CHANNELS) {
                    val mean = MEAN[channel]
                    val deviation = DEVIATION[channel]
                    for (index in 0 until plane) {
                        val value = (pixels[index * CHANNELS + channel].toInt() and 0xFF) / 255f
                        tensor[channel * plane + index] = (value - mean) / deviation
                    }
                }
                return tensor
            } finally {
                resized.release()
            }
        } finally {
            rgb.release()
        }
    }

    private const val CHANNELS = 3

    /** ImageNet's per-channel mean and deviation, as both published pipelines state them. */
    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val DEVIATION = floatArrayOf(0.229f, 0.224f, 0.225f)
}
