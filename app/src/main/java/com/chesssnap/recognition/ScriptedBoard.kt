package com.chesssnap.recognition

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square

/**
 * Board Reads to script a [FakeBoardRecogniser] with.
 *
 * They stand in for the real recogniser until it lands (#7): the app reads every gallery photo as
 * [initialPosition], and a test scripts whichever read it needs to drive a screen down a branch.
 */
object ScriptedBoard {

    /** The board filling the whole photo: corners at (0,0), (1,0), (1,1) and (0,1). */
    val wholePhoto = BoardQuad(
        topLeft = PhotoPoint(x = 0f, y = 0f),
        topRight = PhotoPoint(x = 1f, y = 0f),
        bottomRight = PhotoPoint(x = 1f, y = 1f),
        bottomLeft = PhotoPoint(x = 0f, y = 1f),
    )

    /**
     * A Board Read of [pieces], with every square it does not name empty, every square read with
     * [confidence], and the board filling the whole photo.
     */
    fun of(
        pieces: Map<Square, Piece>,
        orientation: Orientation = Orientation.WHITE_AT_BOTTOM,
        confidence: Confidence = Confidence(1f),
    ): RecognitionResult.BoardRead = RecognitionResult.BoardRead(
        quad = wholePhoto,
        squares = allSquares.associateWith { square -> ReadSquare(pieces[square], confidence) },
        orientation = orientation,
    )

    /** A photo of a board in the initial position, read as White at the bottom. */
    val initialPosition: RecognitionResult.BoardRead by lazy { of(initialPositionPieces) }

    private val backRank = listOf(
        PieceType.ROOK,
        PieceType.KNIGHT,
        PieceType.BISHOP,
        PieceType.QUEEN,
        PieceType.KING,
        PieceType.BISHOP,
        PieceType.KNIGHT,
        PieceType.ROOK,
    )

    private val initialPositionPieces: Map<Square, Piece> = buildMap {
        for (file in 0..7) {
            put(Square(file = file, rank = 0), Piece(Color.WHITE, backRank[file]))
            put(Square(file = file, rank = 1), Piece(Color.WHITE, PieceType.PAWN))
            put(Square(file = file, rank = 6), Piece(Color.BLACK, PieceType.PAWN))
            put(Square(file = file, rank = 7), Piece(Color.BLACK, backRank[file]))
        }
    }

    private val allSquares: List<Square> = (0..7).flatMap { rank ->
        (0..7).map { file -> Square(file = file, rank = rank) }
    }
}
