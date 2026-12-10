package com.chesssnap.editor

import com.chesssnap.core.Piece
import com.chesssnap.core.Position
import com.chesssnap.core.Square
import com.chesssnap.recognition.Confidence
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.UnclearSquares
import com.chesssnap.recognition.turned
import com.chesssnap.scan.other

/**
 * What a tap on a square puts there: the brush the owner has picked, and it stays picked.
 *
 * [None] is a brush nobody has chosen yet — the first tap on a square only points at it, which is what
 * lets "tap a square, then a piece in the palette" place the piece. [Empty] is the eraser: it clears a
 * square without disturbing the rest, exactly as a long press does.
 */
sealed interface Brush {

    /** Nothing chosen yet: tapping a square only points at it. */
    data object None : Brush

    /** The eraser: tapping a square empties it. */
    data object Empty : Brush

    /** [piece] is placed on every square tapped, until another brush is chosen. */
    data class Placing(val piece: Piece) : Brush
}

/**
 * Everything the Board editor holds: the Position every Correction edits and the exporters will read,
 * the Orientation the Board is shown in, the read's Confidence behind each square, the sticky [brush],
 * and the [selected] square.
 *
 * The state is immutable and every Correction is a function of it, so what a tap, a long press, a drag,
 * a reset or Next unclear does is tested on the JVM without a screen, and the screen is left with
 * nothing to decide. The editor starts from what Confirm handed on ([of]) and never rewrites the
 * declared fields (ADR-0002): it holds the same Position the owner is about to export, and a Correction
 * here is a Correction everywhere.
 *
 * A square the owner has corrected is no longer unclear. The Confidence pointed at the squares most
 * likely to be wrong (ADR-0009); once a person has said what stands there, the guess has been answered
 * and continuing to point at it would hide the squares still worth checking.
 */
data class BoardEditorState(
    val position: Position,
    val orientation: Orientation,
    val confidence: Map<Square, Confidence>,
    val brush: Brush = Brush.None,
    val selected: Square? = null,
) {

    /** The squares still worth checking, in algebraic order: what Next unclear steps through. */
    val unclearSquares: List<Square>
        get() = UnclearSquares.ofConfidences(confidence)

    /**
     * The brush is now [brush], and the square the owner is pointing at — if there is one — takes it,
     * so "tap a square, then a piece in the palette" needs no second tap. Pointing at a square means
     * tapping it, long-pressing it or reaching it with Next unclear; a drag does not, because a drag
     * has already finished its Correction.
     */
    fun choose(brush: Brush): BoardEditorState {
        val chosen = copy(brush = brush)
        return selected?.let { chosen.applyBrush(it) } ?: chosen
    }

    /** A tap on [square]: the brush goes there, or with no brush chosen yet, the square is pointed at. */
    fun tap(square: Square): BoardEditorState = applyBrush(square)

    /** A long press on [square]: that square is emptied and the rest of the Board is left alone. */
    fun clear(square: Square): BoardEditorState = place(square, piece = null)

    /**
     * A drag from [from] to [to]: the piece travels, whatever stood on [to] is replaced, and the square
     * it left is empty. A drag that goes nowhere, or starts on an empty square, changes nothing.
     *
     * No square is left selected: a drag has finished its Correction, so choosing a palette piece next
     * must not quietly overwrite the piece that was just moved.
     */
    fun move(from: Square, to: Square): BoardEditorState {
        val piece = position.pieceAt(from)
        if (from == to || piece == null) return this

        return copy(
            position = position.withPiece(to, piece).withoutPiece(from),
            confidence = confidence.certain(to).certain(from),
            selected = null,
        )
    }

    /** The starting placement, with the declared fields, Orientation and brush the owner set kept. */
    fun restoreInitialPosition(): BoardEditorState = resetTo(Position.initial().pieces)

    /** Every square empty, with the declared fields, Orientation and brush the owner set kept. */
    fun clearBoard(): BoardEditorState = resetTo(emptyMap())

    private fun resetTo(pieces: Map<Square, Piece>): BoardEditorState = copy(
        position = position.copy(pieces = pieces),
        confidence = confidence.certainEverywhere(),
        selected = null,
    )

    /**
     * The Board the other way round: Rotate and Flip are one Correction (ADR-0009), so the Orientation,
     * every square's piece, every Confidence, the en passant target and the square being looked at all
     * turn together, and the Position the owner will export is what the screen shows.
     */
    fun turn(): BoardEditorState = copy(
        position = position.turned(),
        orientation = orientation.other,
        confidence = confidence.mapKeys { (square, _) -> square.turned() },
        selected = selected?.turned(),
    )

    /** The square Next unclear goes to: the next one still worth checking, round the Board and back. */
    fun nextUnclear(): BoardEditorState {
        val unclear = unclearSquares
        if (unclear.isEmpty()) return this

        val next = unclear[(unclear.indexOf(selected) + 1) % unclear.size]
        return copy(selected = next)
    }

    private fun applyBrush(square: Square): BoardEditorState = when (val brush = brush) {
        Brush.None -> copy(selected = square)
        Brush.Empty -> place(square, piece = null)
        is Brush.Placing -> place(square, piece = brush.piece)
    }

    private fun place(square: Square, piece: Piece?): BoardEditorState = copy(
        position = if (piece == null) position.withoutPiece(square) else position.withPiece(square, piece),
        confidence = confidence.certain(square),
        selected = square,
    )

    companion object {

        /**
         * The editor for [board]: the Position Confirm handed on, with every Confidence and the
         * Orientation it is shown in. The declared fields are their empty FEN values, because no
         * photograph can show them and the owner declares them in Position details (ADR-0002).
         */
        fun of(board: RecognitionResult.BoardRead): BoardEditorState = BoardEditorState(
            position = Position(pieces = board.pieces),
            orientation = board.orientation,
            confidence = board.squares.mapValues { (_, square) -> square.confidence },
        )
    }
}

/** The Confidence a square the owner has looked at carries: certain, because a person has said so. */
private val Certain = Confidence(1f)

private fun Map<Square, Confidence>.certain(square: Square): Map<Square, Confidence> = this + (square to Certain)

private fun Map<Square, Confidence>.certainEverywhere(): Map<Square, Confidence> = mapValues { Certain }

private fun Position.withPiece(square: Square, piece: Piece): Position = copy(pieces = pieces + (square to piece))

private fun Position.withoutPiece(square: Square): Position = copy(pieces = pieces - square)

/** [this] Position the other way round, which is what the Board shows and exports after a turn. */
private fun Position.turned(): Position = copy(
    pieces = pieces.mapKeys { (square, _) -> square.turned() },
    enPassantTarget = enPassantTarget?.turned(),
)
