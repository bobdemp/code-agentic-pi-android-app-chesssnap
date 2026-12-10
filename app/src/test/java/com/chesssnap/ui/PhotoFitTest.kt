package com.chesssnap.ui

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhotoFitTest {

    private fun assertRect(expected: PhotoRect, actual: PhotoRect) {
        for ((what, pair) in listOf(
            "left" to (expected.left to actual.left),
            "top" to (expected.top to actual.top),
            "width" to (expected.width to actual.width),
            "height" to (expected.height to actual.height),
        )) {
            assertTrue(abs(pair.first - pair.second) < 0.000_1f, "$what: expected ${pair.first}, was ${pair.second}")
        }
    }

    @Test
    fun `a tall photo is letterboxed sideways in a square box`() {
        // A 80×120 photo in a 100×100 box: full height, 100 × 80/120 wide, centred.
        assertRect(
            PhotoRect(left = 100f / 6f, top = 0f, width = 200f / 3f, height = 100f),
            fittedPhotoRect(photoWidth = 80f, photoHeight = 120f, boxWidth = 100f, boxHeight = 100f),
        )
    }

    @Test
    fun `a wide photo is letterboxed top and bottom in a square box`() {
        assertRect(
            PhotoRect(left = 0f, top = 25f, width = 100f, height = 50f),
            fittedPhotoRect(photoWidth = 200f, photoHeight = 100f, boxWidth = 100f, boxHeight = 100f),
        )
    }

    @Test
    fun `a photo that already fits keeps the box's proportions`() {
        assertRect(
            PhotoRect(left = 0f, top = 0f, width = 100f, height = 100f),
            fittedPhotoRect(photoWidth = 100f, photoHeight = 100f, boxWidth = 100f, boxHeight = 100f),
        )
    }

    @Test
    fun `a box with no room in it draws no photo`() {
        val empty = PhotoRect(left = 0f, top = 0f, width = 0f, height = 0f)

        assertEquals(empty, fittedPhotoRect(photoWidth = 80f, photoHeight = 120f, boxWidth = 0f, boxHeight = 100f))
        assertEquals(empty, fittedPhotoRect(photoWidth = 0f, photoHeight = 0f, boxWidth = 100f, boxHeight = 100f))
    }
}
