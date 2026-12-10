package com.chesssnap.recognition

/**
 * One corner of the board in the photo, as a fraction of the photo's width and height: [x] is 0 at
 * the left edge and 1 at the right, [y] is 0 at the top edge and 1 at the bottom.
 *
 * Fractions rather than pixels, so a Board Read does not depend on the size the photo happened to be
 * decoded at.
 */
data class PhotoPoint(val x: Float, val y: Float)

/** The board's four corners in the photo, in the order they go round the board's outline. */
data class BoardQuad(
    val topLeft: PhotoPoint,
    val topRight: PhotoPoint,
    val bottomRight: PhotoPoint,
    val bottomLeft: PhotoPoint,
)
