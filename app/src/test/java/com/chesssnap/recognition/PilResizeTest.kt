package com.chesssnap.recognition

import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.opencv.core.CvType
import org.opencv.core.Mat

/**
 * The classifier input resize, byte for byte against PIL.
 *
 * The expected digests are PIL's own output: the spike's classifiers preprocess with
 * `Image.resize(size, BILINEAR)`, so the port has to be that filter and not a lookalike. The source is
 * a 37×23 RGB gradient built from the same formula on both sides, and every digest below covers all
 * of the resized bytes — one for an upscale, one for the occupancy classifier's 2:1 reduction, one for
 * a reduction that lands between pixels, and one that is a pure downscale.
 *
 * ```python
 * data = bytes((x * 7 + y * 13 + c * 29) % 256 for y in range(23) for x in range(37) for c in range(3))
 * print(hashlib.sha256(Image.frombytes("RGB", (37, 23), data).resize(size, Image.BILINEAR).tobytes()).hexdigest())
 * ```
 */
class PilResizeTest {

    private val goldens = mapOf(
        (224 to 224) to "a8b26b7ba6d2c1025a28cf379dc872b55f856e97b1d2b8a69dc91f9547e4fd04",
        (100 to 100) to "11e1e61a316b5bfc330d94b25054a28bbd946a570f2d99cede4083d90b1d8710",
        (13 to 7) to "aa9b69e2310cb7303d6f5c09df1a1cd32e962cfb717edceff31bcefeecbb9d82",
        (74 to 46) to "e979d096762579ec43c62b7511d79cfba61824a48ca3fd5afcd67fbcebf4c52e",
    )

    @Test
    fun `a resize lands on the same bytes PIL produces`() {
        DesktopOpenCv.load()
        val source = gradient()
        try {
            for ((size, expected) in goldens) {
                val resized = PilResize.bilinear(source, size.first, size.second)
                try {
                    val bytes = ByteArray(size.first * size.second * 3)
                    resized.get(0, 0, bytes)
                    assertEquals(expected, sha256(bytes), "resize to $size")
                } finally {
                    resized.release()
                }
            }
        } finally {
            source.release()
        }
    }

    @Test
    fun `an upscale keeps the corners it started from`() {
        DesktopOpenCv.load()
        val source = gradient()
        val resized = PilResize.bilinear(source, 224, 224)
        try {
            // The top left of the gradient is 0,29,58 in every channel's turn, and survives the resize.
            assertEquals(0, pixel(resized, 0, 0, 0))
            assertEquals(29, pixel(resized, 0, 0, 1))
            assertEquals(58, pixel(resized, 0, 0, 2))
        } finally {
            resized.release()
            source.release()
        }
    }

    private fun gradient(): Mat {
        val mat = Mat(23, 37, CvType.CV_8UC3)
        val bytes = ByteArray(23 * 37 * 3)
        for (y in 0 until 23) {
            for (x in 0 until 37) {
                for (channel in 0 until 3) {
                    bytes[(y * 37 + x) * 3 + channel] = ((x * 7 + y * 13 + channel * 29) % 256).toByte()
                }
            }
        }
        mat.put(0, 0, bytes)
        return mat
    }

    private fun pixel(mat: Mat, row: Int, column: Int, channel: Int): Int =
        mat.get(row, column)[channel].toInt() and 0xFF

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
