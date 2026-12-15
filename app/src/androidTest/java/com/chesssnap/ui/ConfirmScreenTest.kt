package com.chesssnap.ui

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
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
import com.chesssnap.recognition.UnclearSquares
import com.chesssnap.recognition.insetOutline
import com.chesssnap.ui.theme.ChessSnapTheme
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private fun string(id: Int, vararg args: String): String = context.getString(id, *args)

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
        standInBoard: Boolean = false,
        fontScale: Float = 1f,
        onUseBoard: (RecognitionResult.BoardRead) -> Unit = {},
        onRetake: () -> Unit = {},
        onChooseAnother: () -> Unit = {},
        onAdjust: (BoardQuad) -> Unit = {},
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                ChessSnapTheme {
                    ConfirmScreen(
                        scan = scan,
                        result = result,
                        standInBoard = standInBoard,
                        onUseBoard = onUseBoard,
                        onRetake = onRetake,
                        onChooseAnother = onChooseAnother,
                        onAdjust = onAdjust,
                    )
                }
            }
        }
    }

    private fun click(id: Int) {
        compose.onNodeWithContentDescription(string(id)).performClick()
    }

    /** What a screen reader hears for a square of a read, built from the app's own words. */
    private fun announced(square: Square, piece: Piece?): String =
        if (piece == null) {
            string(R.string.confirm_square_description_empty, square.name)
        } else {
            string(
                R.string.confirm_square_description,
                square.name,
                string(colourWord(piece.color)),
                string(kindWord(piece.type)),
            )
        }

    /** Every square of [board] as the screen should announce it, unclear ones included. */
    private fun announced(board: RecognitionResult.BoardRead): List<Pair<Square, String>> =
        UnclearSquares.of(board.squares).let { unclear ->
            board.squares.map { (square, read) ->
                val words = announced(square, read.piece)
                square to if (square in unclear) {
                    string(R.string.board_square_description_unclear, words)
                } else {
                    words
                }
            }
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
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_bottom_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_top_description)).assertIsDisplayed()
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
    fun theReadsPiecesAreDrawnOverThePhoto() {
        showConfirm(recognised(ScriptedBoard.initialPosition), scan = photo)

        compose.onNodeWithContentDescription(string(R.string.confirm_photo_description)).assertIsDisplayed()
        // The pieces the read put on the photo, drawn where their squares are.
        compose.onNodeWithTag(ghostPieceTag(Square.of("a1"))).assertIsDisplayed()
        compose.onNodeWithTag(ghostPieceTag(Square.of("e8"))).assertIsDisplayed()
        // A square the read found empty gets no ghost, only its words.
        compose.onNodeWithTag(ghostPieceTag(Square.of("e4"))).assertDoesNotExist()
        compose.onNodeWithContentDescription(announced(Square.of("e4"), null)).assertIsDisplayed()
    }

    @Test
    fun aBuildThatCarriesNoWeightsSaysItsBoardIsAStandInRatherThanARead() {
        showConfirm(recognised(ScriptedBoard.initialPosition), scan = photo, standInBoard = true)

        compose.onNodeWithText(string(R.string.confirm_stand_in_board_notice)).assertIsDisplayed()
    }

    @Test
    fun aBuildThatCarriesItsWeightsDoesNotCallItsBoardAStandIn() {
        showConfirm(recognised(ScriptedBoard.initialPosition), scan = photo)

        compose.onNodeWithText(string(R.string.confirm_stand_in_board_notice)).assertDoesNotExist()
    }

    @Test
    fun everySquareOfTheReadIsAnnouncedOverThePhoto() {
        val read = ScriptedBoard.initialPosition
        showConfirm(recognised(read), scan = photo)

        val squares = announced(read)
        assertEquals(64, squares.toSet().size)
        for ((_, words) in squares) {
            compose.onNodeWithContentDescription(words).assertExists()
        }
    }

    @Test
    fun theSquaresTheReadWasUnsureAboutAreMarkedAndTheCountAgrees() {
        val board = withUnclearSquares(ScriptedBoard.initialPosition, count = 9)
        showConfirm(recognised(board), scan = photo)

        // One mark per uncertain square, and the line under the photo states the same number.
        assertEquals(9, compose.onAllNodesWithTag(UnclearMarkerTag).fetchSemanticsNodes().size)
        compose.onNodeWithText(quantity(R.plurals.confirm_unclear_squares, 9)).assertIsDisplayed()

        // The squares carrying the mark are exactly the squares announced as unclear, one story not two.
        assertEquals(
            9,
            compose.onAllNodes(hasContentDescription("unclear", substring = true)).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun theReadingIsAChoiceAndTheRotateAndFlipPairIsGone() {
        showConfirm(recognised(ScriptedBoard.initialPosition), scan = photo)

        // Issue #54 took the pair out: "Rotate" and "Flip" were one Correction under two words, and
        // between them neither button moved anything on the screen. The reading is a choice instead,
        // in the two orientations' own words (ADR-0009).
        compose.onNodeWithText(string(R.string.confirm_orientation_white_at_bottom_label)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.confirm_orientation_white_at_top_label)).assertIsDisplayed()
        compose.onNodeWithText("Rotate").assertDoesNotExist()
        compose.onNodeWithText("Flip").assertDoesNotExist()
    }

    @Test
    fun choosingTheOtherReadingTurnsTheBoardAndUseBoardHandsOnWhatIsShown() {
        val read = recognised(ScriptedBoard.initialPosition)
        var used: RecognitionResult.BoardRead? = null
        showConfirm(read, scan = photo, onUseBoard = { used = it })

        // Read with White at the bottom: the photo's bottom left corner is a1 and its top right h8.
        compose.onNodeWithContentDescription("a1, white rook").assertIsDisplayed()
        compose.onNodeWithContentDescription("h8, black rook").assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_bottom_description)).assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_top_description)).assertIsNotSelected()

        click(R.string.confirm_orientation_white_at_top_description)

        // The same cells, named the other way round: the ghost in the photo's bottom left is now h8.
        compose.onNodeWithContentDescription("h8, white rook").assertIsDisplayed()
        compose.onNodeWithContentDescription("a1, black rook").assertIsDisplayed()
        compose.onNodeWithTag(ghostPieceTag(Square.of("h8"))).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_top_description)).assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_bottom_description))
            .assertIsNotSelected()

        click(R.string.confirm_orientation_white_at_bottom_description)

        compose.onNodeWithContentDescription("a1, white rook").assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_bottom_description)).assertIsSelected()

        // Choosing the proposed reading again hands on the read exactly as it arrived: turning is a
        // rename, so a turn and a turn back leave every square, confidence and corner where it was.
        click(R.string.confirm_use_board_description)

        assertEquals(read, used)

        click(R.string.confirm_orientation_white_at_top_description)
        click(R.string.confirm_use_board_description)

        assertEquals(Orientation.WHITE_AT_TOP, used?.orientation)
        // The corners swap: the piece that was in the photo's bottom left corner, a1, is now h8, and
        // the black rook that was on a8 is now called a1.
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), used?.squares?.getValue(Square.of("h8"))?.piece)
        assertEquals(Piece(Color.BLACK, PieceType.ROOK), used?.squares?.getValue(Square.of("a1"))?.piece)
    }

    @Test
    fun bothReadingsStayOnScreenAtTheLargestFont() {
        showConfirm(recognised(ScriptedBoard.initialPosition), scan = photo, fontScale = 2f)

        // Two readings side by side are wider than a small phone at the largest system font, so the row
        // is a FlowRow: they wrap onto a second line rather than one being pushed off the edge.
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        for (description in listOf(
            string(R.string.confirm_orientation_white_at_bottom_description),
            string(R.string.confirm_orientation_white_at_top_description),
        )) {
            val bounds = compose.onNodeWithContentDescription(description)
                .assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertTrue(
                "$description should stay inside the screen, was $bounds in $screen",
                bounds.left >= screen.left && bounds.right <= screen.right,
            )
        }
    }

    @Test
    fun anEmptyBoardReadIsShownAsAnEmptyBoard() {
        showConfirm(recognised(ScriptedBoard.of(emptyMap())), scan = photo)

        compose.onNodeWithContentDescription(string(R.string.confirm_photo_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(announced(Square.of("a1"), null)).assertIsDisplayed()
        compose.onNodeWithContentDescription(announced(Square.of("e4"), null)).assertIsDisplayed()
        compose.onNodeWithTag(ghostPieceTag(Square.of("a1"))).assertDoesNotExist()

        // An empty board is a read, not a failure: neither failure body is on screen.
        compose.onNodeWithText(string(R.string.confirm_no_board_message)).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.confirm_unreadable_board_message)).assertDoesNotExist()
    }

    @Test
    fun noBoardFoundSaysSoAndShowsNothingThatWasNotRead() {
        showConfirm(recognised(RecognitionResult.NoBoardFound), scan = photo)

        compose.onNodeWithText(string(R.string.confirm_no_board_message)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.confirm_unreadable_board_message)).assertDoesNotExist()
        compose.onNodeWithTag(ghostPieceTag(Square.of("a1"))).assertDoesNotExist()
        compose.onNodeWithContentDescription(announced(Square.of("a1"), null)).assertDoesNotExist()
    }

    @Test
    fun anUnreadableBoardKeepsItsOwnBodyAndShowsNothingThatWasNotRead() {
        showConfirm(recognised(RecognitionResult.UnreadableBoard), scan = photo)

        compose.onNodeWithText(string(R.string.confirm_unreadable_board_message)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.confirm_no_board_message)).assertDoesNotExist()
        compose.onNodeWithTag(ghostPieceTag(Square.of("a1"))).assertDoesNotExist()
        compose.onNodeWithContentDescription(announced(Square.of("a1"), null)).assertDoesNotExist()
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

        // The proposal is the reading that starts chosen, so what the screen states is a state, not a
        // sentence the owner has to tell apart from the two controls under it.
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_bottom_description)).assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_top_description)).assertIsNotSelected()

        click(R.string.confirm_use_board_description)

        assertEquals(Orientation.WHITE_AT_BOTTOM, used?.orientation)
    }

    @Test
    fun aBoardThatWouldPutAPawnOnABackRankIsProposedTheOtherWayRound() {
        val pawn = Piece(Color.WHITE, PieceType.PAWN)
        val read = recognised(ScriptedBoard.of(mapOf(Square.of("a8") to pawn)))

        showConfirm(read)

        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_top_description)).assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_bottom_description))
            .assertIsNotSelected()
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
