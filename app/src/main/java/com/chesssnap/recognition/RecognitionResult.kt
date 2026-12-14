package com.chesssnap.recognition

import com.chesssnap.core.Piece
import com.chesssnap.core.Square

/**
 * What a Scan produced (see `app/CONTEXT.md`): one of three things, and the app tells its owner
 * which, in plain language, rather than leaving them looking for a board it cannot find.
 */
sealed interface RecognitionResult {

    /** There is no chessboard in the picture. */
    data object NoBoardFound : RecognitionResult

    /** There is a board in the picture, but its outline or grid could not be established. */
    data object UnreadableBoard : RecognitionResult

    /**
     * All 64 squares were read: the board's [quad] in the photo, a piece or an empty square for each
     * of the 64 [squares] with its [ReadSquare.confidence], and the [orientation] it was read in.
     *
     * When the owner adjusted the Outline, [quad] is that outline: the four corners the squares were
     * actually read inside, which is what Confirm draws back over the photo.
     */
    data class BoardRead(
        val quad: BoardQuad,
        val squares: Map<Square, ReadSquare>,
        val orientation: Orientation,
    ) : RecognitionResult {

        init {
            // A map cannot repeat a square and an 8×8 board has only 64 of them, so 64 entries is
            // every square there is: a read missing one cannot be built at all.
            require(squares.size == SQUARE_COUNT) {
                "a Board Read holds all $SQUARE_COUNT squares, was ${squares.size}"
            }
        }

        /** The pieces of the read, without the Confidences: what FEN, PGN and the editor need. */
        val pieces: Map<Square, Piece>
            get() = squares.mapNotNull { (square, read) -> read.piece?.let { square to it } }.toMap()
    }
}

/** An 8×8 board has 64 squares, and a Board Read has all of them. */
private const val SQUARE_COUNT = 64
