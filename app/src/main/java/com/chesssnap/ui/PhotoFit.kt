package com.chesssnap.ui

import androidx.compose.ui.geometry.Offset
import com.chesssnap.recognition.PhotoPoint

/** Where a photo is drawn inside a box, in the box's own pixels: the photo keeps its proportions. */
internal data class PhotoRect(val left: Float, val top: Float, val width: Float, val height: Float) {

    /**
     * Where [point], a fraction of the photo, lands in the box's pixels.
     *
     * Everything drawn over the photo — the grid, the board's outline and the ghost pieces — goes
     * through this one mapping, so no layer can be drawn against a rectangle the photo is not in.
     */
    fun onPhoto(point: PhotoPoint): Offset = Offset(
        x = left + point.x * width,
        y = top + point.y * height,
    )
}

/**
 * Where [photoWidth] by [photoHeight] goes inside a [boxWidth] by [boxHeight] box so the whole photo
 * is visible, centred, and not stretched.
 *
 * The detected board's quad is given in fractions of the photo, so the overlay only draws the board
 * in the right place if it uses the same rectangle the photo was drawn in.
 */
internal fun fittedPhotoRect(
    photoWidth: Float,
    photoHeight: Float,
    boxWidth: Float,
    boxHeight: Float,
): PhotoRect {
    if (photoWidth <= 0f || photoHeight <= 0f || boxWidth <= 0f || boxHeight <= 0f) {
        return PhotoRect(left = 0f, top = 0f, width = 0f, height = 0f)
    }

    val scale = minOf(boxWidth / photoWidth, boxHeight / photoHeight)
    val width = photoWidth * scale
    val height = photoHeight * scale
    return PhotoRect(
        left = (boxWidth - width) / 2f,
        top = (boxHeight - height) / 2f,
        width = width,
        height = height,
    )
}
