package com.chesssnap.recognition

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The board's outline as the owner can move it: four corners in the photo, one at a time.
 *
 * These are the rules the Adjust screen and the recogniser share — a corner is always on the photo, an
 * outline the owner crossed over is not read — so they are pinned here rather than in a screen test.
 */
class BoardQuadTest {

    private val inset = BoardQuad(
        topLeft = PhotoPoint(0.2f, 0.1f),
        topRight = PhotoPoint(0.8f, 0.1f),
        bottomRight = PhotoPoint(0.8f, 0.9f),
        bottomLeft = PhotoPoint(0.2f, 0.9f),
    )

    @Test
    fun `the corners are named the way they go round the outline`() {
        assertEquals(
            listOf(inset.topLeft, inset.topRight, inset.bottomRight, inset.bottomLeft),
            inset.corners,
        )
        assertEquals(inset.topLeft, inset.corner(BoardCorner.TOP_LEFT))
        assertEquals(inset.topRight, inset.corner(BoardCorner.TOP_RIGHT))
        assertEquals(inset.bottomRight, inset.corner(BoardCorner.BOTTOM_RIGHT))
        assertEquals(inset.bottomLeft, inset.corner(BoardCorner.BOTTOM_LEFT))
    }

    @Test
    fun `moving one corner leaves the other three where they were`() {
        val moved = inset.movedTo(BoardCorner.BOTTOM_LEFT, PhotoPoint(0.05f, 0.95f))

        assertEquals(PhotoPoint(0.05f, 0.95f), moved.bottomLeft)
        assertEquals(inset.topLeft, moved.topLeft)
        assertEquals(inset.topRight, moved.topRight)
        assertEquals(inset.bottomRight, moved.bottomRight)
    }

    @Test
    fun `a corner dragged past the edge of the photo is held on the photo`() {
        val moved = inset.movedTo(BoardCorner.TOP_LEFT, PhotoPoint(x = -0.4f, y = 1.7f))

        assertEquals(PhotoPoint(x = 0f, y = 1f), moved.topLeft)
        assertEquals(PhotoPoint(x = 1f, y = 0f), PhotoPoint(x = 1.3f, y = -0.2f).clampedToPhoto())
        assertEquals(inset.bottomRight, moved.bottomRight)
    }

    @Test
    fun `an outline the corners go round is the one that can be read`() {
        assertTrue(inset.isUsableOutline)
        assertTrue(wholePhotoOutline.isUsableOutline)
        // A board seen at an angle: still four corners in order.
        assertTrue(
            BoardQuad(
                PhotoPoint(0.3f, 0.1f),
                PhotoPoint(0.8f, 0.2f),
                PhotoPoint(0.9f, 0.9f),
                PhotoPoint(0.1f, 0.8f),
            ).isUsableOutline,
        )
    }

    @Test
    fun `an outline whose corners cross is not one that can be read`() {
        // The bottom-left corner dragged above the top-left: the four sides no longer go round.
        val crossed = inset.movedTo(BoardCorner.BOTTOM_LEFT, PhotoPoint(0.2f, 0.05f))

        assertFalse(crossed.isUsableOutline)
    }

    @Test
    fun `two corners on top of each other are not an outline`() {
        val pinched = inset.movedTo(BoardCorner.TOP_RIGHT, inset.topLeft)

        assertFalse(pinched.isUsableOutline)
    }

    @Test
    fun `a flat outline is not one that can be read`() {
        val flat = BoardQuad(
            PhotoPoint(0.1f, 0.5f),
            PhotoPoint(0.4f, 0.5f),
            PhotoPoint(0.7f, 0.5f),
            PhotoPoint(0.4f, 0.5f),
        )

        assertFalse(flat.isUsableOutline)
    }

    @Test
    fun `the whole photo is the outline a read of it reports`() {
        assertEquals(
            BoardQuad(
                topLeft = PhotoPoint(0f, 0f),
                topRight = PhotoPoint(1f, 0f),
                bottomRight = PhotoPoint(1f, 1f),
                bottomLeft = PhotoPoint(0f, 1f),
            ),
            wholePhotoOutline,
        )
    }

    @Test
    fun `an outline is inset from the photo edges by the same fraction on every side`() {
        assertEquals(
            BoardQuad(
                topLeft = PhotoPoint(0.1f, 0.1f),
                topRight = PhotoPoint(0.9f, 0.1f),
                bottomRight = PhotoPoint(0.9f, 0.9f),
                bottomLeft = PhotoPoint(0.1f, 0.9f),
            ),
            insetOutline(0.1f),
        )
    }
}
