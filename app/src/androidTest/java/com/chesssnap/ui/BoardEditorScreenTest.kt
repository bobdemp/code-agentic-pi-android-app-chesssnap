package com.chesssnap.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import com.chesssnap.editor.BoardEditorState
import com.chesssnap.editor.Brush
import com.chesssnap.recognition.Confidence
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.ScriptedBoard
import com.chesssnap.ui.theme.ChessSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Board editor as its owner meets it: the board that was read, the coordinates, the palette, the
 * gestures and their non-gesture equivalents, the resets, and the squares the read was unsure about.
 *
 * The state is held the way the app holds it — outside the screen — so each test can read the Position
 * the owner would export after the corrections they just made.
 */
@RunWith(AndroidJUnit4::class)
class BoardEditorScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var editor: MutableState<BoardEditorState>

    private val read = ScriptedBoard.initialPosition

    private fun string(id: Int): String = context.getString(id)

    private fun string(id: Int, vararg args: String): String = context.getString(id, *args)

    private fun quantity(id: Int, count: Int): String = context.resources.getQuantityString(id, count, count)

    private fun show(
        board: RecognitionResult.BoardRead = read,
        onBack: () -> Unit = {},
        onShowExport: () -> Unit = {},
        fontScale: Float = 1f,
    ) {
        compose.setContent {
            editor = remember { mutableStateOf(BoardEditorState.of(board)) }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                ChessSnapTheme {
                    BoardEditorScreen(
                        state = editor.value,
                        onStateChange = { editor.value = it },
                        onBack = onBack,
                        onShowExport = onShowExport,
                        modifier = Modifier,
                    )
                }
            }
        }
    }

    private fun state(): BoardEditorState = editor.value

    private fun square(description: String) = compose.onNodeWithContentDescription(description)

    /** Where the node described as [description] sits, so a test can say that nothing moved. */
    private fun describedBounds(description: String): Rect =
        compose.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot

    /** Where the node reading [text] sits, for the same reason. */
    private fun textBounds(text: String): Rect =
        compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot

    /** The file label along the left edge of the board: a is leftmost with White at the bottom. */
    private fun leftmostFileLabel(): String = ('a'..'h')
        .flatMap { file ->
            compose.onAllNodesWithText(file.toString()).fetchSemanticsNodes()
                .map { file to it.boundsInRoot }
        }
        .minBy { (_, bounds) -> bounds.left }
        .first
        .toString()

    private fun tap(description: String) = square(description).performClick()

    private fun palettePiece(piece: Piece) = tap(
        string(R.string.editor_palette_piece_description, colourText(piece.color), kindText(piece.type)),
    )

    // The editor's own words for a colour and a kind, so a test names a palette entry the way the app does.
    private fun colourText(color: Color): String = context.getString(colourWord(color))

    private fun kindText(type: PieceType): String = context.getString(kindWord(type))

    /** [read] with [squares] read with a Confidence that makes them unclear. */
    private fun readWithUnclear(vararg squares: Square): RecognitionResult.BoardRead {
        val unclear = squares.toSet()
        return read.copy(
            squares = read.squares.mapValues { (square, readSquare) ->
                if (square in unclear) readSquare.copy(confidence = Confidence(0.2f)) else readSquare
            },
        )
    }

    @Test
    fun theBoardThatWasReadIsShownWithItsCoordinatesAndTheSamePosition() {
        show()

        square("a1, white rook").assertIsDisplayed()
        square("e1, white king").assertIsDisplayed()
        square("e8, black king").assertIsDisplayed()
        square("e4, empty").assertIsDisplayed()

        // The coordinates are visible around the board, the way the wireframe has them: files along
        // the top and bottom, ranks down both sides.
        compose.onAllNodesWithText("a").fetchSemanticsNodes().let { assertEquals(2, it.size) }
        compose.onAllNodesWithText("8").fetchSemanticsNodes().let { assertEquals(2, it.size) }

        assertEquals(read.pieces, state().position.pieces)
        assertEquals(read.orientation, state().orientation)
    }

    @Test
    fun tappingASquareThenAPalettePiecePlacesItAndTheBrushStaysChosen() {
        show()

        tap("a3, empty")
        palettePiece(Piece(Color.WHITE, PieceType.KNIGHT))

        square("a3, white knight").assertIsDisplayed()
        compose.onNodeWithContentDescription(
            string(R.string.editor_palette_piece_description, "white", "knight"),
        ).assertIsSelected()

        tap("a4, empty")

        square("a4, white knight").assertIsDisplayed()
        assertEquals(
            Piece(Color.WHITE, PieceType.KNIGHT),
            state().position.pieceAt(Square.of("a4")),
        )
        assertEquals(Brush.Placing(Piece(Color.WHITE, PieceType.KNIGHT)), state().brush)
    }

    @Test
    fun choosingThePieceFirstThenTappingSquaresPlacesItOnEachOfThem() {
        show()

        palettePiece(Piece(Color.BLACK, PieceType.QUEEN))
        tap("d5, empty")
        tap("d6, empty")

        square("d5, black queen").assertIsDisplayed()
        square("d6, black queen").assertIsDisplayed()
    }

    @Test
    fun theEmptyBrushClearsTheSquareItIsUsedOn() {
        show()

        tap(string(R.string.editor_palette_empty_description))
        tap("h1, white rook")

        square("h1, empty").assertIsDisplayed()
        square("a1, white rook").assertIsDisplayed()
        assertEquals(Brush.Empty, state().brush)
    }

    @Test
    fun aLongPressClearsOneSquareAndLeavesTheRestAlone() {
        show()

        square("h1, white rook").performTouchInput { longClick() }

        square("h1, empty").assertIsDisplayed()
        square("g1, white knight").assertIsDisplayed()
        square("a1, white rook").assertIsDisplayed()
    }

    @Test
    fun draggingAPieceToAnotherSquareMovesIt() {
        show()

        square("e2, white pawn").performTouchInput {
            down(center)
            moveBy(Offset(0f, -height * 2f))
            up()
        }

        square("e4, white pawn").assertIsDisplayed()
        square("e2, empty").assertIsDisplayed()
    }

    @Test
    fun draggingAPieceOffTheBoardDeletesIt() {
        show()

        square("a1, white rook").performTouchInput {
            down(center)
            moveBy(Offset(-width * 2f, 0f))
            up()
        }

        square("a1, empty").assertIsDisplayed()
        assertEquals(null, state().position.pieceAt(Square.of("a1")))
    }

    @Test
    fun clearBoardEmptiesEverySquareAndInitialPositionIsGone() {
        show()

        tap(string(R.string.editor_clear_board_description))
        square("a1, empty").assertIsDisplayed()
        square("e8, empty").assertIsDisplayed()
        assertEquals(0, state().position.pieces.size)

        compose.onNodeWithText("Initial position").assertDoesNotExist()
    }

    @Test
    fun flipTurnsTheBoardWithItsPiecesAndItsCoordinates() {
        show()

        // Rotate is gone: a board seen from above is turned by one word, Flip.
        compose.onNodeWithContentDescription(string(R.string.board_rotate_description)).assertDoesNotExist()
        val before = square("a1, white rook").fetchSemanticsNode().boundsInRoot
        assertEquals("a", leftmostFileLabel())

        tap(string(R.string.board_flip_description))

        // The pieces move on screen with the board: White's rook was along the bottom and is now along
        // the top, while its Position is untouched. The files and ranks are read off the same
        // Orientation, so the letters change too: h is now the leftmost file.
        val after = square("a1, white rook").fetchSemanticsNode().boundsInRoot
        assertTrue("a1 should move from the bottom to the top, was $before, now $after", after.top < before.top)
        assertEquals("h", leftmostFileLabel())
        assertEquals(Orientation.WHITE_AT_TOP, state().orientation)
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), state().position.pieceAt(Square.of("a1")))
        assertEquals(Piece(Color.BLACK, PieceType.ROOK), state().position.pieceAt(Square.of("a8")))
    }

    @Test
    fun theOrientationCaptionAndTheNoUnclearMessageAreGone() {
        show()

        compose.onNodeWithText("White\'s first rank at the bottom").assertDoesNotExist()
        compose.onNodeWithText("White\'s first rank at the top").assertDoesNotExist()
        compose.onNodeWithText("No squares to check").assertDoesNotExist()
    }

    @Test
    fun aSquareTheReadWasUnsureAboutIsMarkedAndAnnounced() {
        show(readWithUnclear(Square.of("a8"), Square.of("d5")))

        square("a8, black rook, unclear").assertIsDisplayed()
        square("d5, empty, unclear").assertIsDisplayed()
        square("e4, empty").assertIsDisplayed()
        compose.onNodeWithText(quantity(R.plurals.editor_unclear_squares, 2)).assertIsDisplayed()
    }

    @Test
    fun nextUnclearVisitsExactlyTheUnclearSquaresOneAtATimeAndComesBackRound() {
        show(readWithUnclear(Square.of("h1"), Square.of("a8"), Square.of("d5")))

        val next = string(R.string.editor_next_unclear_description)

        tap(next)
        compose.onNodeWithText(string(R.string.editor_checking_square, "a8")).assertIsDisplayed()

        tap(next)
        compose.onNodeWithText(string(R.string.editor_checking_square, "d5")).assertIsDisplayed()

        tap(next)
        compose.onNodeWithText(string(R.string.editor_checking_square, "h1")).assertIsDisplayed()

        tap(next)
        compose.onNodeWithText(string(R.string.editor_checking_square, "a8")).assertIsDisplayed()
    }

    @Test
    fun namingTheSquareToCheckDoesNotMoveTheBoardOrThePalette() {
        show(readWithUnclear(Square.of("b6"), Square.of("d5")))

        val count = quantity(R.plurals.editor_unclear_squares, 2)
        val palette = string(R.string.editor_palette_empty_description)
        // Where the board sits, and where the controls under it sit, before any square is named.
        val board = describedBounds("a1, white rook")
        val countBounds = textBounds(count)
        val paletteBounds = describedBounds(palette)

        tap(string(R.string.editor_next_unclear_description))

        compose.onNodeWithText(string(R.string.editor_checking_square, "b6")).assertIsDisplayed()

        // Naming b6 fills the second line of the status block. The block keeps that line's room whether
        // or not a square is named, because the board above takes whatever the rest of the screen
        // leaves: a line that appeared and vanished would resize the board and jump every control
        // under it (Issue #53).
        assertEquals(
            "the board should not move when the square to check is named",
            board,
            describedBounds("a1, white rook"),
        )
        assertEquals("the count should not move when the square to check is named", countBounds, textBounds(count))
        assertEquals(
            "the palette should not move when the square to check is named",
            paletteBounds,
            describedBounds(palette),
        )

        // Moving on to the next square changes the words, not the room they take.
        tap(string(R.string.editor_next_unclear_description))

        compose.onNodeWithText(string(R.string.editor_checking_square, "d5")).assertIsDisplayed()
        assertEquals("the board should stay put as the walk moves on", board, describedBounds("a1, white rook"))
        assertEquals("the palette should stay put as the walk moves on", paletteBounds, describedBounds(palette))
    }

    @Test
    fun namingTheSquareToCheckDoesNotMoveTheBoardAtTheLargestFont() {
        show(readWithUnclear(Square.of("b6"), Square.of("d5")), fontScale = 2f)

        val board = describedBounds("a1, white rook")

        tap(string(R.string.editor_next_unclear_description))

        // The reserved line is one body-small line tall at whatever type scale the owner set, so
        // naming a square stays free of movement however large the font: the status block under the
        // board is the only thing that may grow.
        compose.onNodeWithText(string(R.string.editor_checking_square, "b6")).assertIsDisplayed()
        assertEquals(
            "the board should not move when the square to check is named, whatever the font scale",
            board,
            describedBounds("a1, white rook"),
        )
    }

    @Test
    fun correctingTheOnlyUnclearSquareTakesTheNextUnclearAffordanceAway() {
        show(readWithUnclear(Square.of("d5")))

        tap("d5, empty, unclear")
        palettePiece(Piece(Color.WHITE, PieceType.ROOK))

        square("d5, white rook").assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.editor_next_unclear_description)).assertDoesNotExist()
        compose.onNodeWithText("No squares to check").assertDoesNotExist()
    }

    @Test
    fun whenNoSquareIsUnclearNextUnclearIsNotOffered() {
        show()

        compose.onNodeWithContentDescription(string(R.string.editor_next_unclear_description)).assertDoesNotExist()
        compose.onNodeWithText("No squares to check").assertDoesNotExist()
    }

    @Test
    fun everyPaletteEntryIsLabelledAndTheEmptyBrushIsOneOfThem() {
        show()

        for (color in Color.entries) {
            for (type in PieceType.entries) {
                compose.onNodeWithContentDescription(
                    string(R.string.editor_palette_piece_description, colourText(color), kindText(type)),
                ).assertIsDisplayed()
            }
        }
        compose.onNodeWithContentDescription(string(R.string.editor_palette_empty_description)).assertIsDisplayed()
        // The brush is the domain's empty brush, but its label is the word owners reach for: Clear.
        assertEquals("Clear", string(R.string.editor_palette_empty_label))
    }

    @Test
    fun aScreenReaderHearsEverySquareAsItsNameAndOccupant() {
        show()

        square("a8, black rook").assertIsDisplayed()
        square("d1, white queen").assertIsDisplayed()
        square("h2, white pawn").assertIsDisplayed()
        square("c5, empty").assertIsDisplayed()
        // The glyphs are decoration: a square is announced once, as words.
        compose.onNodeWithText("♜").assertDoesNotExist()
    }

    @Test
    fun backLeavesTheEditorFromAnArrow() {
        var backs = 0
        show(onBack = { backs++ })

        tap(string(R.string.editor_back_description))

        assertEquals(1, backs)
        compose.onNodeWithText("Back").assertDoesNotExist()
    }

    @Test
    fun theEditorOffersExportAndPositionDetailsIsGone() {
        var exports = 0
        show(onShowExport = { exports++ })

        tap(string(R.string.editor_export_description))

        assertEquals(1, exports)
        compose.onNodeWithText("Position details").assertDoesNotExist()
    }

    @Test
    fun theSideToMoveControlNamesBothColoursAndShowsWhichOneIsSelected() {
        show()
        val before = state().position.pieces

        // The owner asked for this label in these words (Issue #52), not for a Turn label.
        assertEquals("Who's Turn", string(R.string.editor_side_to_move_label))
        compose.onNodeWithText(string(R.string.editor_side_to_move_label)).assertIsDisplayed()
        compose.onNodeWithText("White").assertIsDisplayed()
        compose.onNodeWithText("Black").assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.editor_side_to_move_white_description))
            .assertIsDisplayed()
            .assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.editor_side_to_move_black_description))
            .assertIsDisplayed()
            .assertIsNotSelected()

        tap(string(R.string.editor_side_to_move_black_description))

        // Choosing a colour declares only the side to move: nothing else about the Position moves.
        assertEquals(Color.BLACK, state().position.sideToMove)
        assertEquals(before, state().position.pieces)
        compose.onNodeWithContentDescription(string(R.string.editor_side_to_move_black_description)).assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.editor_side_to_move_white_description)).assertIsNotSelected()

        tap(string(R.string.editor_side_to_move_white_description))

        assertEquals(Color.WHITE, state().position.sideToMove)
        assertEquals(before, state().position.pieces)
        compose.onNodeWithContentDescription(string(R.string.editor_side_to_move_white_description)).assertIsSelected()
    }

    @Test
    fun theSideToMoveControlSitsBeforeNextUnclearOnTheSameLine() {
        show(readWithUnclear(Square.of("a8")))

        val turn = compose.onNodeWithContentDescription(string(R.string.editor_side_to_move_white_description))
            .fetchSemanticsNode().boundsInRoot
        val next = compose.onNodeWithContentDescription(string(R.string.editor_next_unclear_description))
            .fetchSemanticsNode().boundsInRoot

        // The issue swaps the two controls around: who moves next is on the left, Next unclear on the right.
        assertTrue("the side-to-move control should start left of Next unclear, was $turn and $next", turn.left < next.left)
        assertTrue(
            "the two controls should share the row, was $turn and $next",
            turn.top < next.bottom && next.top < turn.bottom,
        )
    }

    @Test
    fun theSideToMoveControlAndNextUnclearStayOnScreenAtTheLargestFont() {
        show(readWithUnclear(Square.of("a8")), fontScale = 2f)

        // With the largest system font the controls wrap inside the screen instead of one being pushed
        // off its edge, which is why the status line is a FlowRow rather than a Row.
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        for (description in listOf(
            string(R.string.editor_side_to_move_white_description),
            string(R.string.editor_side_to_move_black_description),
            string(R.string.editor_next_unclear_description),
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
}
