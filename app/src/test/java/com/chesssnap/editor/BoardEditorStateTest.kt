package com.chesssnap.editor

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Position
import com.chesssnap.core.Square
import com.chesssnap.recognition.Confidence
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.ScriptedBoard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The editor's whole state and every Correction, without a screen: what "Use board" hands over, what a
 * tap, a long press, a drag and the resets do to it, and which squares Next unclear visits.
 */
class BoardEditorStateTest {

    private val read = ScriptedBoard.initialPosition

    private val whiteKnight = Piece(Color.WHITE, PieceType.KNIGHT)
    private val whiteQueen = Piece(Color.WHITE, PieceType.QUEEN)

    private val a3 = Square.of("a3")
    private val a4 = Square.of("a4")
    private val d5 = Square.of("d5")
    private val e4 = Square.of("e4")
    private val h1 = Square.of("h1")
    private val a8 = Square.of("a8")

    private fun BoardEditorState.tap(square: String): BoardEditorState = tap(Square.of(square))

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
    fun `the editor starts from the board that was read`() {
        val state = BoardEditorState.of(read)

        assertEquals(read.pieces, state.position.pieces)
        assertEquals(read.orientation, state.orientation)
        assertEquals(read.squares.mapValues { (_, square) -> square.confidence }, state.confidence)
        assertEquals(Brush.None, state.brush)
        assertNull(state.selected)
    }

    @Test
    fun `the Position it starts from declares only what a photograph shows`() {
        val position = BoardEditorState.of(read).position

        assertEquals(Color.WHITE, position.sideToMove)
        assertEquals(emptySet(), position.castlingRights)
        assertNull(position.enPassantTarget)
        assertEquals(0, position.halfmoveClock)
        assertEquals(1, position.fullmoveNumber)
    }

    @Test
    fun `tapping a square and then a palette piece places that piece there`() {
        val state = BoardEditorState.of(read).tap(a3).choose(Brush.Placing(whiteKnight))

        assertEquals(whiteKnight, state.position.pieceAt(a3))
        assertEquals(Brush.Placing(whiteKnight), state.brush)
        assertEquals(a3, state.selected)
    }

    @Test
    fun `the brush stays chosen so the next tap places the same piece`() {
        val state = BoardEditorState.of(read)
            .tap(a3)
            .choose(Brush.Placing(whiteKnight))
            .tap(a4)

        assertEquals(whiteKnight, state.position.pieceAt(a3))
        assertEquals(whiteKnight, state.position.pieceAt(a4))
        assertEquals(Brush.Placing(whiteKnight), state.brush)
        assertEquals(a4, state.selected)
    }

    @Test
    fun `the empty brush clears the square it is used on`() {
        val state = BoardEditorState.of(read).tap(h1).choose(Brush.Empty)

        assertNull(state.position.pieceAt(h1))
        assertEquals(Brush.Empty, state.brush)
    }

    @Test
    fun `a long press clears one square and leaves the rest of the board alone`() {
        val before = BoardEditorState.of(read)

        val after = before.clear(h1)

        assertNull(after.position.pieceAt(h1))
        assertEquals(before.position.pieces - h1, after.position.pieces)
        assertEquals(h1, after.selected)
    }

    @Test
    fun `dragging a piece to another square moves it`() {
        val state = BoardEditorState.of(read).move(from = Square.of("e2"), to = e4)

        assertNull(state.position.pieceAt(Square.of("e2")))
        assertEquals(Piece(Color.WHITE, PieceType.PAWN), state.position.pieceAt(e4))
        // A drag finishes its Correction: no square is left waiting for a palette piece.
        assertNull(state.selected)
    }

    @Test
    fun `choosing a piece after a drag does not overwrite the piece that was just moved`() {
        val state = BoardEditorState.of(read)
            .move(from = Square.of("e2"), to = e4)
            .choose(Brush.Placing(whiteQueen))

        assertEquals(Brush.Placing(whiteQueen), state.brush)
        assertEquals(Piece(Color.WHITE, PieceType.PAWN), state.position.pieceAt(e4))
        assertNull(state.selected)
    }

    @Test
    fun `a long press leaves the square waiting for the piece that belongs there`() {
        val state = BoardEditorState.of(read)
            .clear(a3)
            .choose(Brush.Placing(whiteKnight))

        assertEquals(whiteKnight, state.position.pieceAt(a3))
    }

    @Test
    fun `dragging a piece onto an occupied square replaces what was there`() {
        val state = BoardEditorState.of(read).move(from = Square.of("e2"), to = Square.of("d2"))

        assertNull(state.position.pieceAt(Square.of("e2")))
        assertEquals(Piece(Color.WHITE, PieceType.PAWN), state.position.pieceAt(Square.of("d2")))
        // One piece, the last one moved: the pawn that stood on d2 was replaced, not stacked under.
        assertEquals(31, state.position.pieces.size)
    }

    @Test
    fun `a drag onto the square a piece is already on changes nothing`() {
        val before = BoardEditorState.of(read)

        assertEquals(before, before.move(from = e4, to = e4))
        assertEquals(before, before.move(from = Square.of("e2"), to = Square.of("e2")))
    }

    @Test
    fun `dragging an empty square leaves the board alone`() {
        val before = BoardEditorState.of(read)

        assertEquals(before, before.move(from = e4, to = d5))
    }

    @Test
    fun `initial position puts the starting placement back`() {
        val state = BoardEditorState.of(read).tap(a3).choose(Brush.Placing(whiteQueen)).clear(h1)
            .restoreInitialPosition()

        assertEquals(Position.initial().pieces, state.position.pieces)
        assertEquals(emptyList(), state.unclearSquares)
    }

    @Test
    fun `initial position leaves the declared fields the owner stated alone`() {
        val declared = Position.initial().copy(
            sideToMove = Color.BLACK,
            enPassantTarget = Square.of("e3"),
            halfmoveClock = 4,
            fullmoveNumber = 12,
        )
        val state = BoardEditorState.of(read).copy(position = declared).clearBoard().restoreInitialPosition()

        assertEquals(Color.BLACK, state.position.sideToMove)
        assertEquals(Square.of("e3"), state.position.enPassantTarget)
        assertEquals(4, state.position.halfmoveClock)
        assertEquals(12, state.position.fullmoveNumber)
    }

    @Test
    fun `clear board empties every square`() {
        val state = BoardEditorState.of(read).clearBoard()

        assertEquals(emptyMap(), state.position.pieces)
        assertEquals(emptyList(), state.unclearSquares)
    }

    @Test
    fun `clear board leaves the declared fields the owner stated alone`() {
        val declared = Position.initial().copy(sideToMove = Color.BLACK, fullmoveNumber = 3)
        val state = BoardEditorState.of(read).copy(position = declared).clearBoard()

        assertEquals(Color.BLACK, state.position.sideToMove)
        assertEquals(3, state.position.fullmoveNumber)
    }

    @Test
    fun `initial position and clear board keep the brush the owner chose`() {
        val brushing = BoardEditorState.of(read).tap(a3).choose(Brush.Placing(whiteKnight))

        assertEquals(Brush.Placing(whiteKnight), brushing.restoreInitialPosition().brush)
        assertEquals(Brush.Placing(whiteKnight), brushing.clearBoard().brush)
    }

    @Test
    fun `turning the board renames every square and keeps the piece the photo had there`() {
        val state = BoardEditorState.of(read).turn()

        assertEquals(Orientation.WHITE_AT_TOP, state.orientation)
        // A half turn: the photo's bottom-left corner is now the top-right one, and each square's
        // piece travelled with it.
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), state.position.pieceAt(a8))
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), state.position.pieceAt(Square.of("h8")))
        assertEquals(Piece(Color.BLACK, PieceType.ROOK), state.position.pieceAt(h1))
        assertEquals(Piece(Color.BLACK, PieceType.ROOK), state.position.pieceAt(Square.of("a1")))
        assertEquals(Piece(Color.BLACK, PieceType.PAWN), state.position.pieceAt(Square.of("a2")))
    }

    @Test
    fun `turning the board turns its Confidences, its en passant target and the square it was pointing at`() {
        val state = BoardEditorState.of(readWithUnclear(d5))
            .copy(position = Position(pieces = read.pieces, enPassantTarget = Square.of("e3")), selected = d5)
            .turn()

        assertEquals(listOf(e4), state.unclearSquares)
        assertEquals(Square.of("d6"), state.position.enPassantTarget)
        assertEquals(e4, state.selected)
    }

    @Test
    fun `turning the board twice puts it back the way it was`() {
        val once = BoardEditorState.of(read).tap(a3).choose(Brush.Placing(whiteKnight))

        val twice = once.turn().turn()

        assertEquals(once.position, twice.position)
        assertEquals(once.orientation, twice.orientation)
        assertEquals(once.confidence, twice.confidence)
        assertEquals(once.selected, twice.selected)
        assertEquals(once.brush, twice.brush)
    }

    @Test
    fun `the editor points at the squares the read was unsure about`() {
        val state = BoardEditorState.of(readWithUnclear(h1, a8, d5))

        assertEquals(listOf(a8, d5, h1), state.unclearSquares)
    }

    @Test
    fun `placing a piece makes that square one the owner has settled`() {
        val state = BoardEditorState.of(readWithUnclear(e4, d5))
            .tap(e4)
            .choose(Brush.Placing(whiteQueen))

        assertEquals(listOf(d5), state.unclearSquares)
    }

    @Test
    fun `clearing a square makes it one the owner has settled`() {
        val state = BoardEditorState.of(readWithUnclear(e4, d5)).clear(d5)

        assertEquals(listOf(e4), state.unclearSquares)
    }

    @Test
    fun `moving a piece settles both the square it left and the square it went to`() {
        val state = BoardEditorState.of(readWithUnclear(Square.of("e2"), d5))
            .move(from = Square.of("e2"), to = e4)

        assertEquals(listOf(d5), state.unclearSquares)
    }

    @Test
    fun `initial position and clear board settle every square`() {
        val unclear = BoardEditorState.of(readWithUnclear(h1, a8, d5))

        assertEquals(emptyList(), unclear.restoreInitialPosition().unclearSquares)
        assertEquals(emptyList(), unclear.clearBoard().unclearSquares)
    }

    @Test
    fun `next unclear visits exactly the unclear squares, one at a time, and comes back round`() {
        val state = BoardEditorState.of(readWithUnclear(h1, a8, d5))

        val first = state.nextUnclear()
        val second = first.nextUnclear()
        val third = second.nextUnclear()
        val fourth = third.nextUnclear()

        assertEquals(a8, first.selected)
        assertEquals(d5, second.selected)
        assertEquals(h1, third.selected)
        assertEquals(a8, fourth.selected)
    }

    @Test
    fun `next unclear starts at the first unclear square even when another square is selected`() {
        val state = BoardEditorState.of(readWithUnclear(h1, a8)).tap(e4)

        assertEquals(a8, state.nextUnclear().selected)
    }

    @Test
    fun `next unclear skips a square the owner has settled`() {
        val state = BoardEditorState.of(readWithUnclear(h1, a8, d5))
            .tap(a8)
            .choose(Brush.Empty)

        assertEquals(listOf(d5, h1), state.unclearSquares)
        assertEquals(d5, state.nextUnclear().selected)
    }

    @Test
    fun `next unclear leaves a settled board alone`() {
        val state = BoardEditorState.of(read).tap(e4)

        assertEquals(state, state.nextUnclear())
    }
}
