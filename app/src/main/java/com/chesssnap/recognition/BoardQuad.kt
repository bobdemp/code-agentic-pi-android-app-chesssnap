package com.chesssnap.recognition

import kotlin.math.abs

/**
 * One corner of the board in the photo, as a fraction of the photo's width and height: [x] is 0 at
 * the left edge and 1 at the right, [y] is 0 at the top edge and 1 at the bottom.
 *
 * Fractions rather than pixels, so a Board Read does not depend on the size the photo happened to be
 * decoded at.
 */
data class PhotoPoint(val x: Float, val y: Float) {

    /** The same point held on the photo: a corner is never dragged past an edge. */
    fun clampedToPhoto(): PhotoPoint = PhotoPoint(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f))
}

/** The board's four corners in the photo, in the order they go round the board's outline. */
data class BoardQuad(
    val topLeft: PhotoPoint,
    val topRight: PhotoPoint,
    val bottomRight: PhotoPoint,
    val bottomLeft: PhotoPoint,
) {

    /** The four corners in the order they go round, which is the order [BoardCorner] names. */
    val corners: List<PhotoPoint> get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    /** One corner by name. */
    fun corner(corner: BoardCorner): PhotoPoint = when (corner) {
        BoardCorner.TOP_LEFT -> topLeft
        BoardCorner.TOP_RIGHT -> topRight
        BoardCorner.BOTTOM_RIGHT -> bottomRight
        BoardCorner.BOTTOM_LEFT -> bottomLeft
    }

    /** The same outline with [corner] moved to [point], which is held on the photo. */
    fun movedTo(corner: BoardCorner, point: PhotoPoint): BoardQuad {
        val held = point.clampedToPhoto()
        return when (corner) {
            BoardCorner.TOP_LEFT -> copy(topLeft = held)
            BoardCorner.TOP_RIGHT -> copy(topRight = held)
            BoardCorner.BOTTOM_RIGHT -> copy(bottomRight = held)
            BoardCorner.BOTTOM_LEFT -> copy(bottomLeft = held)
        }
    }

    /**
     * Whether the four corners are an outline a board can be read inside: they go round a convex
     * quadrilateral, in order, and no two neighbours stand on top of each other.
     *
     * The owner sets these corners by hand, so this is the one thing that stops a crossed or pinched
     * outline from being warped: the warp of a folded outline reads a board that is not there.
     */
    val isUsableOutline: Boolean
        get() {
            val points = corners
            for (index in points.indices) {
                val from = points[index]
                val to = points[(index + 1) % points.size]
                if (maxOf(abs(to.x - from.x), abs(to.y - from.y)) < MIN_OUTLINE_SIDE) return false
            }

            var turn = 0
            for (index in points.indices) {
                val a = points[index]
                val b = points[(index + 1) % points.size]
                val c = points[(index + 2) % points.size]
                val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
                if (abs(cross) < MIN_OUTLINE_TURN) return false
                val sign = if (cross > 0f) 1 else -1
                if (turn == 0) turn = sign else if (sign != turn) return false
            }
            return true
        }
}

/** The corner of the photo's own outline a [BoardQuad] names. */
enum class BoardCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_RIGHT, BOTTOM_LEFT }

/** The photo's own corners: an outline that fills the whole photo. */
val wholePhotoOutline = BoardQuad(
    topLeft = PhotoPoint(x = 0f, y = 0f),
    topRight = PhotoPoint(x = 1f, y = 0f),
    bottomRight = PhotoPoint(x = 1f, y = 1f),
    bottomLeft = PhotoPoint(x = 0f, y = 1f),
)

/** The photo's outline pulled [margin] in from every edge: where an adjustment starts when no board was read. */
fun insetOutline(margin: Float): BoardQuad {
    require(margin in 0f..0.5f) { "an inset is a fraction of half a photo at most, was $margin" }
    return BoardQuad(
        topLeft = PhotoPoint(x = margin, y = margin),
        topRight = PhotoPoint(x = 1f - margin, y = margin),
        bottomRight = PhotoPoint(x = 1f - margin, y = 1f - margin),
        bottomLeft = PhotoPoint(x = margin, y = 1f - margin),
    )
}

/** Two neighbouring corners closer than this, as a share of the photo, are on top of each other. */
private const val MIN_OUTLINE_SIDE = 0.01f

/** A corner the owner has made exactly straight with its neighbours is not a corner. */
private const val MIN_OUTLINE_TURN = 1e-6f
