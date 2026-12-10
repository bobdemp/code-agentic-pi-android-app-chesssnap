package com.chesssnap.ui

/** Where a photo is drawn inside a box, in the box's own pixels: the photo keeps its proportions. */
internal data class PhotoRect(val left: Float, val top: Float, val width: Float, val height: Float)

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
