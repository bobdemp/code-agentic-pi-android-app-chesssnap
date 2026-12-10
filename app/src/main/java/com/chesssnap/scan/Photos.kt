package com.chesssnap.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * The photo a Scan carries, turned the way the owner framed or chose it and held in memory.
 *
 * A camera's JPEG pixels are in sensor order and a gallery photo may carry any EXIF orientation, so
 * a Scan that was handed over as it came would need every reader — the Confirm overlay today, the
 * Recogniser tomorrow (#7) — to remember the metadata and get it right. Turning the photo once, here,
 * makes a Scan simply the picture the owner saw: its corners are the photo's corners, and the board's
 * quad means the same thing to everything above the seam. Nothing is written to storage (ADR-0003).
 */
internal object Photos {

    /** The largest side a Scan's photo is kept at: 256 pixels per square of an 8×8 board, and no more. */
    const val MAX_SIDE = 2048

    /** The quality the photo is re-encoded at: a check by eye and a board to read, not a print. */
    private const val JPEG_QUALITY = 90

    /**
     * [bytes] turned upright by [rotationDegrees] clockwise, re-encoded as a JPEG in memory.
     *
     * Bytes no decoder can read are returned untouched, so a broken Scan still reaches the surfaces
     * that explain it rather than disappearing here.
     */
    fun upright(bytes: ByteArray, rotationDegrees: Int): ByteArray {
        val decoded = decode(bytes, maxSide = MAX_SIDE) ?: return bytes

        val turned = if (rotationDegrees % FULL_TURN == 0) {
            decoded
        } else {
            Bitmap.createBitmap(
                decoded,
                0,
                0,
                decoded.width,
                decoded.height,
                Matrix().apply { postRotate(rotationDegrees.toFloat()) },
                true,
            ).also { if (it !== decoded) decoded.recycle() }
        }

        return ByteArrayOutputStream().use { out ->
            turned.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            turned.recycle()
            out.toByteArray()
        }
    }

    /**
     * [bytes] decoded at no more than [maxSide] pixels on its longest side, or `null` when no decoder
     * can read it. The photo is only ever downsampled, never enlarged.
     */
    fun decode(bytes: ByteArray, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxSide || bounds.outHeight / sampleSize > maxSide) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /**
     * The clockwise rotation [bytes] needs to be shown upright according to its EXIF data, or `0` when
     * it carries none — a PNG, a stripped photo, or bytes that are not an image at all.
     */
    fun exifRotation(bytes: ByteArray): Int = try {
        // A mirrored orientation is not a rotation, and a photograph of a board is not mirrored.
        ByteArrayInputStream(bytes).use { ExifInterface(it).rotationDegrees }
    } catch (exception: Exception) {
        0
    }

    private const val FULL_TURN = 360
}
