package com.chesssnap.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chesssnap.R
import com.chesssnap.core.Color as PieceColor
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square

/**
 * What a square is, in words a screen reader can say: `e4, white knight`, `e4, empty`, or
 * `e4, white knight, unclear` when the read is one the owner should still check.
 *
 * The board a Scan was read as and the editor name a square the same way, and say whether it is
 * unclear the same way, so a square does not change how it is announced when the owner moves from
 * Confirm to correcting it.
 */
@Composable
internal fun squareDescription(square: Square, piece: Piece?, unclear: Boolean): String {
    val words = if (piece == null) {
        stringResource(R.string.confirm_square_description_empty, square.name)
    } else {
        stringResource(
            R.string.confirm_square_description,
            square.name,
            stringResource(colourWord(piece.color)),
            stringResource(kindWord(piece.type)),
        )
    }
    return if (unclear) stringResource(R.string.board_square_description_unclear, words) else words
}

/** A palette entry, in words: `Place a white knight — …`, so a screen reader can pick the brush. */
@Composable
internal fun palettePieceDescription(piece: Piece): String = stringResource(
    R.string.editor_palette_piece_description,
    stringResource(colourWord(piece.color)),
    stringResource(kindWord(piece.type)),
)

@StringRes
internal fun colourWord(color: PieceColor): Int = when (color) {
    PieceColor.WHITE -> R.string.piece_colour_white
    PieceColor.BLACK -> R.string.piece_colour_black
}

@StringRes
internal fun kindWord(type: PieceType): Int = when (type) {
    PieceType.KING -> R.string.piece_king
    PieceType.QUEEN -> R.string.piece_queen
    PieceType.ROOK -> R.string.piece_rook
    PieceType.BISHOP -> R.string.piece_bishop
    PieceType.KNIGHT -> R.string.piece_knight
    PieceType.PAWN -> R.string.piece_pawn
}
