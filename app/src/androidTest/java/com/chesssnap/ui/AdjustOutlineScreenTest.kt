package com.chesssnap.ui

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.PhotoPoint
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.insetOutline
import com.chesssnap.ui.theme.ChessSnapTheme
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The screen the owner adjusts a board's outline on (ADR-0013): the four corners, what Read board hands
 * on, and what a photo that cannot be shown leaves them.
 */
@RunWith(AndroidJUnit4::class)
class AdjustOutlineScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int): String = context.getString(id)

    private fun string(id: Int, vararg args: String): String = context.getString(id, *args)

    private fun corner(corner: Int): String =
        string(R.string.adjust_corner_description, string(corner))

    /** A photo held in memory, as the gallery and the shutter both hand one over. */
    private val photo: Scan by lazy {
        val bitmap: Bitmap = Bitmap.createBitmap(80, 120, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        bitmap.recycle()
        Scan(bytes)
    }

    /** Bytes no image decoder can read: there is no photo to drag an outline over. */
    private val unreadablePhoto = Scan(byteArrayOf(1, 2, 3))

    private fun show(
        outline: BoardQuad = insetOutline(0.1f),
        scan: Scan = photo,
        onRead: (BoardQuad) -> Unit = {},
        onCancel: () -> Unit = {},
    ) {
        compose.setContent {
            ChessSnapTheme {
                AdjustOutlineScreen(scan = scan, outline = outline, onRead = onRead, onCancel = onCancel)
            }
        }
    }

    private fun click(id: Int) = compose.onNodeWithContentDescription(string(id)).performClick()

    @Test
    fun theFourCornersAreOnTheOutlineAndNamedForAScreenReader() {
        show()

        compose.onNodeWithContentDescription(string(R.string.adjust_photo_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(corner(R.string.adjust_corner_top_left)).assertIsDisplayed()
        compose.onNodeWithContentDescription(corner(R.string.adjust_corner_top_right)).assertIsDisplayed()
        compose.onNodeWithContentDescription(corner(R.string.adjust_corner_bottom_right)).assertIsDisplayed()
        compose.onNodeWithContentDescription(corner(R.string.adjust_corner_bottom_left)).assertIsDisplayed()
    }

    @Test
    fun readBoardReadsInsideTheOutlineThatIsShowing() {
        val outline = insetOutline(0.1f)
        var read: BoardQuad? = null
        show(outline, onRead = { read = it })

        click(R.string.adjust_read_description)

        assertEquals(outline, read)
    }

    @Test
    fun draggingACornerMovesItAndReadHandsOnTheMovedOutline() {
        val outline = insetOutline(0.1f)
        var read: BoardQuad? = null
        show(outline, onRead = { read = it })

        compose.onNodeWithContentDescription(corner(R.string.adjust_corner_top_left)).performTouchInput {
            swipe(start = center, end = center + Offset(120f, 40f), durationMillis = 200)
        }

        click(R.string.adjust_read_description)

        val moved = requireNotNull(read)
        assertTrue("the corner did not move right: $moved", moved.topLeft.x > outline.topLeft.x)
        assertTrue("the corner did not move down: $moved", moved.topLeft.y > outline.topLeft.y)
        // Only the corner that was dragged moves.
        assertEquals(outline.topRight, moved.topRight)
        assertEquals(outline.bottomRight, moved.bottomRight)
        assertEquals(outline.bottomLeft, moved.bottomLeft)
    }

    @Test
    fun aScreenReaderCanNudgeACorner() {
        val outline = insetOutline(0.1f)
        var read: BoardQuad? = null
        show(outline, onRead = { read = it })
        val left = string(R.string.adjust_corner_left_description)

        compose.onNodeWithContentDescription(corner(R.string.adjust_corner_top_left))
            .fetchSemanticsNode().config[SemanticsActions.CustomActions]
            .first { it.label == left }
            .action()
        compose.waitForIdle()

        click(R.string.adjust_read_description)

        assertTrue(requireNotNull(read).topLeft.x < outline.topLeft.x)
    }

    @Test
    fun aCrossedOutlineSaysSoAndIsNotRead() {
        val crossed = BoardQuad(
            topLeft = PhotoPoint(0.1f, 0.1f),
            topRight = PhotoPoint(0.9f, 0.1f),
            bottomRight = PhotoPoint(0.9f, 0.9f),
            bottomLeft = PhotoPoint(0.1f, 0.05f),
        )
        show(crossed)

        compose.onNodeWithText(string(R.string.adjust_crossed_message)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.adjust_read_description)).assertIsNotEnabled()
    }

    @Test
    fun cancelGoesBackToTheBoardThatWasRead() {
        var cancelled = 0
        show(onCancel = { cancelled++ })

        click(R.string.adjust_cancel_description)

        assertEquals(1, cancelled)
    }

    @Test
    fun aPhotoThatCannotBeShownSaysSoAndOffersOnlyCancel() {
        show(scan = unreadablePhoto)

        compose.onNodeWithText(string(R.string.adjust_photo_unavailable_message)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.adjust_read_description)).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.adjust_cancel_description)).assertIsDisplayed()
    }
}
