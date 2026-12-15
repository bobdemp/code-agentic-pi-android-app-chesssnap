package com.chesssnap.ui

import androidx.annotation.DrawableRes
import com.chesssnap.R
import com.chesssnap.core.Color as PieceColor
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType

/**
 * The artwork a piece wears on the Board and in the Piece palette.
 *
 * Each of the twelve pieces is its own image, cut from the reference board the owner chose for this
 * app (ADR-0014, ADR-0020): one set of six shapes, inked twice — White's is a light body inside a dark
 * outline, and Black's is that same body and outline with the light and the dark swapped, so the two
 * colours differ in ink and never in shape (Issue #51). The sprite is decoration, because the square
 * already says its occupant in words — a screen reader hears `e4, white knight`, not an image.
 */
internal enum class PieceSprite(
    val colour: PieceColor,
    val type: PieceType,
    @DrawableRes val drawable: Int,
) {
    WHITE_KING(PieceColor.WHITE, PieceType.KING, R.drawable.piece_white_king),
    WHITE_QUEEN(PieceColor.WHITE, PieceType.QUEEN, R.drawable.piece_white_queen),
    WHITE_ROOK(PieceColor.WHITE, PieceType.ROOK, R.drawable.piece_white_rook),
    WHITE_BISHOP(PieceColor.WHITE, PieceType.BISHOP, R.drawable.piece_white_bishop),
    WHITE_KNIGHT(PieceColor.WHITE, PieceType.KNIGHT, R.drawable.piece_white_knight),
    WHITE_PAWN(PieceColor.WHITE, PieceType.PAWN, R.drawable.piece_white_pawn),
    BLACK_KING(PieceColor.BLACK, PieceType.KING, R.drawable.piece_black_king),
    BLACK_QUEEN(PieceColor.BLACK, PieceType.QUEEN, R.drawable.piece_black_queen),
    BLACK_ROOK(PieceColor.BLACK, PieceType.ROOK, R.drawable.piece_black_rook),
    BLACK_BISHOP(PieceColor.BLACK, PieceType.BISHOP, R.drawable.piece_black_bishop),
    BLACK_KNIGHT(PieceColor.BLACK, PieceType.KNIGHT, R.drawable.piece_black_knight),
    BLACK_PAWN(PieceColor.BLACK, PieceType.PAWN, R.drawable.piece_black_pawn),
}

/** The sprite for [piece]: the one that matches both its colour and its kind. */
internal fun pieceSprite(piece: Piece): PieceSprite = when (piece.color) {
    PieceColor.WHITE -> when (piece.type) {
        PieceType.KING -> PieceSprite.WHITE_KING
        PieceType.QUEEN -> PieceSprite.WHITE_QUEEN
        PieceType.ROOK -> PieceSprite.WHITE_ROOK
        PieceType.BISHOP -> PieceSprite.WHITE_BISHOP
        PieceType.KNIGHT -> PieceSprite.WHITE_KNIGHT
        PieceType.PAWN -> PieceSprite.WHITE_PAWN
    }

    PieceColor.BLACK -> when (piece.type) {
        PieceType.KING -> PieceSprite.BLACK_KING
        PieceType.QUEEN -> PieceSprite.BLACK_QUEEN
        PieceType.ROOK -> PieceSprite.BLACK_ROOK
        PieceType.BISHOP -> PieceSprite.BLACK_BISHOP
        PieceType.KNIGHT -> PieceSprite.BLACK_KNIGHT
        PieceType.PAWN -> PieceSprite.BLACK_PAWN
    }
}

/**
 * Whether the cell at [row], [column] of the displayed grid is a light one. The first cell is light,
 * as the reference's `a8` is, and the diagonal alternates from there. A half turn moves a cell by
 * eight rows and eight columns, so the parity — and the tile under a square — survives a flip.
 */
internal fun isLightTile(row: Int, column: Int): Boolean = (row + column) % 2 == 0

/**
 * The tile a square is drawn on: the reference board's own light or dark artwork, bevelled edge and
 * all. The caller decides which from [isLightTile], so turning the board turns the cells with it and
 * never changes a square's colour.
 */
@DrawableRes
internal fun boardTile(light: Boolean): Int =
    if (light) R.drawable.board_tile_light else R.drawable.board_tile_dark
