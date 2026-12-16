package com.chesssnap.recognition

import kotlin.test.Test
import kotlin.test.assertEquals
import org.opencv.core.CvType
import org.opencv.core.Mat

/**
 * The photo as the piece detector's single input: the training pipeline's own preprocessing.
 *
 * The expected values are PIL's, from the same 5×3 BGR source and the same steps the training code takes:
 * decode to RGB, `Image.resize((4, 2), BILINEAR)`, scale to `[0, 1]`, ImageNet mean/std, channels first.
 *
 * ```python
 * data = bytes((x * 7 + y * 13 + c * 29) % 256 for y in range(3) for x in range(5) for c in range(3))
 * bgr = [data[i:i + 3] for i in range(0, len(data), 3)]
 * rgb = bytes(b for (blue, green, red) in bgr for b in (red, green, blue))
 * resized = Image.frombytes("RGB", (5, 3), rgb).resize((4, 2), Image.BILINEAR)
 * means, deviations = (0.485, 0.456, 0.406), (0.229, 0.224, 0.225)
 * tensor = [
 *     (pixel[channel] / 255 - means[channel]) / deviations[channel]
 *     for channel in range(3)
 *     for pixel in resized.getdata()
 * ]
 * ```
 *
 * The list below covers all three channels of both rows of the resized photo, so a swapped channel order, a
 * missing normalisation, a per-crop layout instead of channels-first, or a resize that is not the training
 * pipeline's all move a value that is asserted here.
 */
class DetectorInputTest {

    @Test
    fun `a photo becomes the training pipeline's resized channels-first ImageNet tensor`() {
        DesktopOpenCv.load()
        val image = bgrGradient()
        try {
            val tensor = DetectorInput.tensor(image, width = 4, height = 2)

            assertEquals(PIL_TENSOR.size, tensor.size, "one value per channel, row and column")
            PIL_TENSOR.forEachIndexed { index, expected ->
                assertEquals(expected, tensor[index], TOLERANCE, "tensor value $index")
            }
        } finally {
            image.release()
        }
    }

    /** The 5×3 BGR photo the Python above reads: the same bytes, in the same BGR order a decoded Scan is in. */
    private fun bgrGradient(): Mat {
        val width = 5
        val height = 3
        val bytes = ByteArray(width * height * 3)
        for (y in 0 until height) {
            for (x in 0 until width) {
                for (channel in 0 until 3) {
                    bytes[(y * width + x) * 3 + channel] = ((x * 7 + y * 13 + channel * 29) % 256).toByte()
                }
            }
        }
        return Mat(height, width, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
    }

    private companion object {
        /** How close a value must be to PIL's: float32 arithmetic in Kotlin against Python's doubles. */
        const val TOLERANCE = 1e-6f

        /** PIL's preprocessing of the photo above, to the detector's 4×2 input, channels first. */
        val PIL_TENSOR = floatArrayOf(
            // Red
            -1.004795f, -0.867797f, -0.730799f, -0.593801f,
            -0.730799f, -0.593801f, -0.456803f, -0.319805f,
            // Green
            -1.405462f, -1.265406f, -1.125350f, -0.985294f,
            -1.125350f, -0.985294f, -0.845238f, -0.705182f,
            // Blue
            -1.682440f, -1.543007f, -1.403573f, -1.264139f,
            -1.403573f, -1.264139f, -1.124706f, -0.985272f,
        )
    }
}
