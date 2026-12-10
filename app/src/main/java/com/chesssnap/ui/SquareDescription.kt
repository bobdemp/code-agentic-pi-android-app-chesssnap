package com.chesssnap.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chesssnap.R
import com.chesssnap.core.Color as PieceColor
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import com.chesssnap.recognition.Orientation

/**
 * What a square is, in words a screen reader can say: `e4, white knight`, or `e4, empty`.
 *
 * The board a Scan was read as and the editor name a square the same way, so a square does not change
 * how it is announced when the owner moves from Confirm to correcting it.
 */
@Composable
internal fun squareDescription(square: Square, piece: Piece?): String {
    if (piece == null) {
        return stringResource(R.string.confirm_square_description_empty, square.name)
    }
    val colour = stringResource(colourWord(piece.color))
    val kind = stringResource(kindWord(piece.type))
    return stringResource(R.string.confirm_square_description, square.name, colour, kind)
}

/** [squareDescription] for a square the owner should still check: `e4, white knight, unclear`. */
@Composable
internal fun unclearSquareDescription(square: Square, piece: Piece?): String =
    stringResource(R.string.editor_square_description_unclear, squareDescription(square, piece))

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

/**
 * Which way round the board is being shown, in the two string resources a screen gives it.
 *
 * Confirm says how the read was read; the editor says how the board is shown; both are the same fact
 * about the same Orientation, so the two words live here rather than in each screen.
 */
@Composable
internal fun orientationCaption(
    orientation: Orientation,
    @StringRes whiteAtBottom: Int,
    @StringRes whiteAtTop: Int,
): String = stringResource(
    when (orientation) {
        Orientation.WHITE_AT_BOTTOM -> whiteAtBottom
        Orientation.WHITE_AT_TOP -> whiteAtTop
    },
)
