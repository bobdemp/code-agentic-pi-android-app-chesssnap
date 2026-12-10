package com.chesssnap.recognition

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ScanTest {

    @Test
    fun `two Scans of the same photo are the same Scan`() {
        assertEquals(Scan(byteArrayOf(1, 2, 3)), Scan(byteArrayOf(1, 2, 3)))
        assertEquals(Scan(byteArrayOf(1, 2, 3)).hashCode(), Scan(byteArrayOf(1, 2, 3)).hashCode())
    }

    @Test
    fun `two Scans of different photos are different Scans`() {
        assertNotEquals(Scan(byteArrayOf(1, 2, 3)), Scan(byteArrayOf(3, 2, 1)))
    }
}
