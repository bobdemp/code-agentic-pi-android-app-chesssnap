package com.chesssnap.recognition

import kotlin.math.ceil
import org.opencv.core.CvType
import org.opencv.core.Mat

/**
 * The bilinear resize the Recogniser's training pipelines use, spelled out.
 *
 * Both models the app ships were trained on inputs resized with PIL's `Image.resize(size, BILINEAR)`:
 * the corner model by `tools/corner-model/train.py`, the piece detector by RF-DETR's own dataloader, and
 * the spike measured the two classifiers it replaced the same way. OpenCV's `INTER_LINEAR` is the same
 * filter for an upscale but not for a downscale — it samples a fixed 2×2 neighbourhood where PIL widens
 * the triangle to the scale factor, which is what a photo's 1280 px side becoming 512 px is. Rather than
 * measure a pipeline with a different filter, both models' input is resized the way PIL resizes it.
 *
 * This is a port of the integer path Pillow takes for 8-bit images (`_ImagingResampleHorizontal_8bpc`):
 * the triangle's weights are normalised per output pixel, quantised to 22-bit fixed point, accumulated
 * with a half-step rounding offset, and clipped by shifting back down. Two passes, horizontal then
 * vertical, each writing bytes. The byte-level equality is what makes the app's reads the reads the
 * models were trained and measured at, and [PilResizeTest] pins it against PIL's own output.
 */
internal object PilResize {

    /**
     * [src] (an 8-bit, three-channel RGB image) resized to [width]×[height] the way
     * `Image.fromarray(src).resize((width, height), BILINEAR)` does it.
     */
    fun bilinear(src: Mat, width: Int, height: Int): Mat {
        require(src.type() == CvType.CV_8UC3) { "a model's input is 8-bit RGB, was type ${src.type()}" }
        val inWidth = src.cols()
        val inHeight = src.rows()
        val pixels = ByteArray(inWidth * inHeight * CHANNELS)
        src.get(0, 0, pixels)

        // Horizontally first, as PIL does; the vertical pass then reads that image, not the source.
        val across = ByteArray(width * inHeight * CHANNELS)
        val horizontal = Axis(inWidth, width)
        for (row in 0 until inHeight) {
            for (column in 0 until width) {
                val from = horizontal.start[column]
                val count = horizontal.count[column]
                val weights = horizontal.weights[column]
                for (channel in 0 until CHANNELS) {
                    var sum = ROUNDING
                    for (index in 0 until count) {
                        val value = pixels[(row * inWidth + from + index) * CHANNELS + channel].toInt() and 0xFF
                        sum += value * weights[index]
                    }
                    across[(row * width + column) * CHANNELS + channel] = clip8(sum)
                }
            }
        }

        val out = ByteArray(width * height * CHANNELS)
        val vertical = Axis(inHeight, height)
        for (row in 0 until height) {
            val from = vertical.start[row]
            val count = vertical.count[row]
            val weights = vertical.weights[row]
            for (column in 0 until width) {
                for (channel in 0 until CHANNELS) {
                    var sum = ROUNDING
                    for (index in 0 until count) {
                        val value = across[((from + index) * width + column) * CHANNELS + channel].toInt() and 0xFF
                        sum += value * weights[index]
                    }
                    out[(row * width + column) * CHANNELS + channel] = clip8(sum)
                }
            }
        }

        val resized = Mat(height, width, CvType.CV_8UC3)
        resized.put(0, 0, out)
        return resized
    }

    /** PIL's `clip8`: shift the fixed-point sum back down, and clamp it to a byte. */
    private fun clip8(sum: Int): Byte = (sum shr PRECISION_BITS).coerceIn(0, 255).toByte()

    /** One axis of the resize: where each output pixel's window starts, how wide it is, and its weights. */
    private class Axis(inputSize: Int, outputSize: Int) {
        val start = IntArray(outputSize)
        val count = IntArray(outputSize)
        val weights: Array<IntArray>

        init {
            // PIL scales the filter with the reduction, so a downscale averages the pixels it covers
            // instead of point-sampling a few of them; an upscale keeps the plain triangle.
            val scale = inputSize.toDouble() / outputSize
            val filterScale = maxOf(1.0, scale)
            val support = filterScale
            val slope = 1.0 / filterScale
            // PIL's ksize: the widest window the scaled triangle can ask for, plus its two ends.
            weights = Array(outputSize) { IntArray(ceil(support).toInt() * 2 + 1) }

            for (out in 0 until outputSize) {
                val centre = (out + 0.5) * scale
                var from = (centre - support + 0.5).toInt()
                if (from < 0) from = 0
                var to = (centre + support + 0.5).toInt()
                if (to > inputSize) to = inputSize
                val length = to - from

                var total = 0.0
                val normalised = DoubleArray(length)
                for (index in 0 until length) {
                    val weight = triangle((index + from - centre + 0.5) * slope)
                    normalised[index] = weight
                    total += weight
                }
                for (index in 0 until length) {
                    val weight = if (total == 0.0) normalised[index] else normalised[index] / total
                    // Quantised the way PIL quantises it: 22-bit fixed point, halves away from zero.
                    weights[out][index] =
                        if (weight < 0) (-0.5 + weight * FIXED_POINT).toInt() else (0.5 + weight * FIXED_POINT).toInt()
                }
                start[out] = from
                count[out] = length
            }
        }
    }

    /** PIL's bilinear filter: `1 - |x|` inside the unit interval, zero outside it. */
    private fun triangle(x: Double): Double {
        val distance = kotlin.math.abs(x)
        return if (distance < 1.0) 1.0 - distance else 0.0
    }

    private const val CHANNELS = 3

    /** Pillow's fixed-point precision for 8-bit images: 8 bits of result, 2 of overflow, 22 of fraction. */
    private const val PRECISION_BITS = 32 - 8 - 2

    /** Pillow's rounding offset: half a step, added before the shift back down. */
    private const val ROUNDING = 1 shl (PRECISION_BITS - 1)

    /** The weights' scale: `1 << PRECISION_BITS`. */
    private const val FIXED_POINT = 1 shl PRECISION_BITS
}
