package com.chesssnap.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chesssnap.recognition.Scan
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A Scan's photo comes out the way the owner held the phone, so the board's quad lines up with the
 * pixels for the Confirm overlay and for the Recogniser (#7) alike.
 */
@RunWith(AndroidJUnit4::class)
class PhotosTest {

    /** A 4×2 photo: its left half red and its right half blue, so a quarter turn is visible. */
    private fun redAndBluePhoto(): ByteArray {
        val bitmap: Bitmap = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
        for (x in 0 until 4) {
            for (y in 0 until 2) {
                bitmap.setPixel(x, y, if (x < 2) Color.RED else Color.BLUE)
            }
        }
        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        bitmap.recycle()
        return bytes
    }

    private fun decoded(bytes: ByteArray): Bitmap =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

    private fun assertIsRed(bitmap: Bitmap, x: Int, y: Int) {
        val pixel = bitmap.getPixel(x, y)
        assertTrue("($x, $y) should be red, was ${Integer.toHexString(pixel)}", Color.red(pixel) > 180)
        assertTrue("($x, $y) should be red, was ${Integer.toHexString(pixel)}", Color.blue(pixel) < 80)
    }

    private fun assertIsBlue(bitmap: Bitmap, x: Int, y: Int) {
        val pixel = bitmap.getPixel(x, y)
        assertTrue("($x, $y) should be blue, was ${Integer.toHexString(pixel)}", Color.blue(pixel) > 180)
        assertTrue("($x, $y) should be red, was ${Integer.toHexString(pixel)}", Color.red(pixel) < 80)
    }

    @Test
    fun aPhotoIsTurnedAQuarterTurnClockwiseWhenTheCameraWasHeldSideways() {
        val upright = decoded(Photos.upright(redAndBluePhoto(), rotationDegrees = 90))

        assertEquals(2, upright.width)
        assertEquals(4, upright.height)
        // The red half that was on the left is now along the top.
        assertIsRed(upright, 0, 0)
        assertIsRed(upright, 1, 0)
        assertIsBlue(upright, 0, 3)
        assertIsBlue(upright, 1, 3)
        upright.recycle()
    }

    @Test
    fun aPhotoThatIsAlreadyUprightKeepsItsShape() {
        val upright = decoded(Photos.upright(redAndBluePhoto(), rotationDegrees = 0))

        assertEquals(4, upright.width)
        assertEquals(2, upright.height)
        assertIsRed(upright, 0, 0)
        assertIsBlue(upright, 3, 1)
        upright.recycle()
    }

    @Test
    fun bytesNoDecoderCanReadAreHandedOnUntouched() {
        val broken = byteArrayOf(1, 2, 3)

        assertTrue(broken.contentEquals(Photos.upright(broken, rotationDegrees = 90)))
    }

    @Test
    fun aPhotoWithNoExifDataNeedsNoRotation() {
        assertEquals(0, Photos.exifRotation(redAndBluePhoto()))
        assertEquals(0, Photos.exifRotation(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun aPhotoIsKeptInsideTheMemoryAPhoneCanSpare() {
        val wide: Bitmap = Bitmap.createBitmap(Photos.MAX_SIDE + 100, 4, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().use { out ->
            wide.compress(Bitmap.CompressFormat.JPEG, 100, out)
            out.toByteArray()
        }
        wide.recycle()

        val upright = decoded(Photos.upright(bytes, rotationDegrees = 0))

        assertTrue("a Scan's photo is at most ${Photos.MAX_SIDE} on its longest side", upright.width <= Photos.MAX_SIDE)
        upright.recycle()
    }

    @Test
    fun anUprightPhotoIsStillAScanOfTheSameBytes() {
        val first = Scan(Photos.upright(redAndBluePhoto(), rotationDegrees = 90))
        val second = Scan(Photos.upright(redAndBluePhoto(), rotationDegrees = 90))

        assertEquals(first, second)
    }
}
