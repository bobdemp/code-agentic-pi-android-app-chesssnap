package com.chesssnap.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.Confidence
import com.chesssnap.recognition.FakeBoardRecogniser
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.ScriptedBoard
import com.chesssnap.recognition.insetOutline
import com.chesssnap.ui.theme.ChessSnapTheme
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The three Confirm bodies and what their controls do. Every result comes out of the fake recogniser,
 * so the screen is exercised exactly as the Scan→Confirm path exercises it; the photo is either a
 * real image held in memory or bytes no decoder can read, which is what a broken Scan would be.
 */
@RunWith(AndroidJUnit4::class)
class ConfirmScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int): String = context.getString(id)

    private fun quantity(id: Int, count: Int): String =
        context.resources.getQuantityString(id, count, count)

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

    /** Bytes no image decoder can read, so Confirm has to fall back to the board it was read as. */
    private val unreadablePhoto = Scan(byteArrayOf(1, 2, 3))

    /** The result a Scan produces: the screen never sees a result that a recogniser could not return. */
    private fun recognised(result: RecognitionResult): RecognitionResult =
        FakeBoardRecogniser(result).recognise(unreadablePhoto)

    private fun showConfirm(
        result: RecognitionResult,
        scan: Scan = unreadablePhoto,
        onUseBoard: (RecognitionResult.BoardRead) -> Unit = {},
        onRetake: () -> Unit = {},
        onChooseAnother: () -> Unit = {},
        onAdjust: (BoardQuad) -> Unit = {},
    ) {
        compose.setContent {
            ChessSnapTheme {
                ConfirmScreen(
                    scan = scan,
                    result = result,
                    onUseBoard = onUseBoard,
                    onRetake = onRetake,
                    onChooseAnother = onChooseAnother,
                    onAdjust = onAdjust,
                )
            }
        }
    }

    private fun click(id: Int) {
        compose.onNodeWithContentDescription(string(id)).performClick()
    }

    /** [board] with its first [count] squares read with a confidence that needs checking. */
    private fun withUnclearSquares(board: RecognitionResult.BoardRead, count: Int): RecognitionResult.BoardRead {
        val unclear = board.squares.keys.sortedBy { it.name }.take(count).toSet()
        return board.copy(
            squares = board.squares.mapValues { (square, read) ->
                if (square in unclear) read.copy(confidence = Confidence(0.2f)) else read
            },
        )
    }

    @Test
    fun useBoardHandsOnTheBoardThatWasRead() {
        val boardRead = recognised(ScriptedBoard.initialPosition)
        var used: RecognitionResult.BoardRead? = null
        showConfirm(boardRead, onUseBoard = { used = it })

        click(R.string.confirm_use_board_description)

        assertEquals(boardRead, used)
    }

    @Test
    fun thePhotoIsShownWithTheDetectedBoardOutlinedAndTheGridDrawnOverIt() {
        showConfirm(recognised(ScriptedBoard.initialPosition), scan = photo)

        compose.onNodeWithContentDescription(string(R.string.confirm_photo_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_photo_unavailable_description))
            .assertDoesNotExist()
        // The photo is the board view now; the glyph board is only what a broken photo falls back to.
        compose.onNodeWithContentDescription("a1, white rook").assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.board_rotate_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.board_flip_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).assertIsDisplayed()
    }

    @Test
    fun aPhotoThatCannotBeShownStillLeavesTheBoardThatWasReadOnScreen() {
        showConfirm(recognised(ScriptedBoard.initialPosition))

        compose.onNodeWithContentDescription(string(R.string.confirm_photo_unavailable_description))
            .assertIsDisplayed()
        compose.onNodeWithContentDescription("a1, white rook").assertIsDisplayed()
        compose.onNodeWithContentDescription("e8, black king").assertIsDisplayed()
    }

    @Test
    fun aSquareIsAnnouncedOnceAsWordsNotAsAGlyph() {
        showConfirm(recognised(ScriptedBoard.initialPosition))

        compose.onNodeWithContentDescription("a8, black rook").assertIsDisplayed()
        compose.onNodeWithText("♜").assertDoesNotExist()
    }

    @Test
    fun theNumberOfUnclearSquaresIsShown() {
        val board = withUnclearSquares(ScriptedBoard.initialPosition, count = 9)
        showConfirm(recognised(board))

        compose.onNodeWithText(quantity(R.plurals.confirm_unclear_squares, 9)).assertIsDisplayed()
    }

    @Test
    fun aBoardWithNoUnclearSquaresSaysSo() {
        showConfirm(recognised(ScriptedBoard.initialPosition))

        compose.onNodeWithText(quantity(R.plurals.confirm_unclear_squares, 0)).assertIsDisplayed()
    }

    @Test
    fun aBoardReadAsWhiteAtTheTopIsProposedWhiteAtTheBottom() {
        val read = recognised(ScriptedBoard.of(emptyMap(), orientation = Orientation.WHITE_AT_TOP))
        var used: RecognitionResult.BoardRead? = null
        showConfirm(read, onUseBoard = { used = it })

        compose.onNodeWithText(string(R.string.confirm_orientation_white_at_bottom)).assertIsDisplayed()

        click(R.string.confirm_use_board_description)

        assertEquals(Orientation.WHITE_AT_BOTTOM, used?.orientation)
    }

    @Test
    fun aBoardThatWouldPutAPawnOnABackRankIsProposedTheOtherWayRound() {
        val pawn = Piece(Color.WHITE, PieceType.PAWN)
        val read = recognised(ScriptedBoard.of(mapOf(Square.of("a8") to pawn)))

        showConfirm(read)

        compose.onNodeWithText(string(R.string.confirm_orientation_white_at_top)).assertIsDisplayed()
    }

    @Test
    fun rotateTurnsTheBoardAndUseBoardHandsThatOn() {
        val read = recognised(ScriptedBoard.initialPosition)
        var used: RecognitionResult.BoardRead? = null
        showConfirm(read, onUseBoard = { used = it })

        click(R.string.board_rotate_description)

        compose.onNodeWithText(string(R.string.confirm_orientation_white_at_top)).assertIsDisplayed()

        click(R.string.confirm_use_board_description)

        assertEquals(Orientation.WHITE_AT_TOP, used?.orientation)
        // The corners swap: the piece that was in the photo's bottom left corner, a1, is now h8, and
        // the black rook that was on a8 is now called a1.
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), used?.squares?.getValue(Square.of("h8"))?.piece)
        assertEquals(Piece(Color.BLACK, PieceType.ROOK), used?.squares?.getValue(Square.of("a1"))?.piece)
    }

    @Test
    fun flipTurnsTheBoardTheOtherWayRoundToo() {
        val read = recognised(ScriptedBoard.initialPosition)
        var used: RecognitionResult.BoardRead? = null
        showConfirm(read, onUseBoard = { used = it })

        click(R.string.board_flip_description)

        compose.onNodeWithText(string(R.string.confirm_orientation_white_at_top)).assertIsDisplayed()

        click(R.string.confirm_use_board_description)

        assertEquals(Orientation.WHITE_AT_TOP, used?.orientation)
    }

    @Test
    fun rotateThenFlipPutsTheBoardBackTheWayItWasProposed() {
        val read = recognised(ScriptedBoard.initialPosition)
        var used: RecognitionResult.BoardRead? = null
        showConfirm(read, onUseBoard = { used = it })

        click(R.string.board_rotate_description)
        click(R.string.board_flip_description)

        compose.onNodeWithText(string(R.string.confirm_orientation_white_at_bottom)).assertIsDisplayed()

        click(R.string.confirm_use_board_description)

        assertEquals(read, used)
    }

    @Test
    fun adjustBoardHandsOnTheOutlineThatIsShowing() {
        val read = ScriptedBoard.initialPosition
        var adjusting: BoardQuad? = null
        showConfirm(read, onAdjust = { adjusting = it })

        click(R.string.confirm_adjust_description)

        assertEquals(read.quad, adjusting)
    }

    @Test
    fun aBoardReadOffersAdjustBetweenItsReadAndItsActions() {
        showConfirm(recognised(ScriptedBoard.initialPosition))

        compose.onNodeWithContentDescription(string(R.string.confirm_adjust_description)).assertIsDisplayed()
    }

    @Test
    fun noBoardFoundOffersAdjustStartingFromAnOutlineInsetFromThePhoto() {
        // There is no read to propose an outline, so Adjust starts from the photo with a margin: the
        // owner drags the corners onto the board they can see.
        var adjusting: BoardQuad? = null
        showConfirm(recognised(RecognitionResult.NoBoardFound), onAdjust = { adjusting = it })

        click(R.string.confirm_adjust_description)

        assertEquals(insetOutline(0.1f), adjusting)
    }

    @Test
    fun anUnreadableBoardOffersAdjustToo() {
        var adjusting: BoardQuad? = null
        showConfirm(recognised(RecognitionResult.UnreadableBoard), onAdjust = { adjusting = it })

        click(R.string.confirm_adjust_description)

        assertEquals(insetOutline(0.1f), adjusting)
    }

    @Test
    fun retakeAsksForAnotherPhoto() {
        var retakes = 0
        showConfirm(recognised(RecognitionResult.NoBoardFound), onRetake = { retakes++ })

        click(R.string.confirm_retake_description)

        assertEquals(1, retakes)
    }

    /**
     * The arrow in the top bar asks for another photo, whichever of the three bodies is showing: a
     * Scan the owner does not want costs one press from anywhere on Confirm.
     */
    private fun arrowAsksForAnotherPhoto(result: RecognitionResult) {
        var retakes = 0
        showConfirm(recognised(result), onRetake = { retakes++ })

        click(R.string.confirm_back_description)

        assertEquals(1, retakes)
        // The way back is an arrow, not the word: every back control in the app looks the same.
        compose.onNodeWithText("Back").assertDoesNotExist()
    }

    @Test
    fun aBoardReadGoesBackToTheCameraFromAnArrow() = arrowAsksForAnotherPhoto(ScriptedBoard.initialPosition)

    @Test
    fun noBoardFoundGoesBackToTheCameraFromAnArrow() = arrowAsksForAnotherPhoto(RecognitionResult.NoBoardFound)

    @Test
    fun anUnreadableBoardGoesBackToTheCameraFromAnArrow() = arrowAsksForAnotherPhoto(RecognitionResult.UnreadableBoard)

    @Test
    fun chooseAnotherAsksForAnotherPhoto() {
        var choseAnother = 0
        showConfirm(recognised(RecognitionResult.UnreadableBoard), onChooseAnother = { choseAnother++ })

        click(R.string.confirm_choose_another_description)

        assertEquals(1, choseAnother)
    }
}
