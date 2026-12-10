package com.chesssnap.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import com.chesssnap.core.Color as PieceColor
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.RecognitionResult

/**
 * The board a Scan was read as: 64 squares, laid out the way the board was read, each one labelled for
 * a screen reader with its name and what stands on it.
 *
 * Drawing the photo, the detected quad and the grid over it is issue #5; this is the read itself, so
 * the owner can see what "Use board" would hand on.
 */
@Composable
internal fun BoardReadPreview(board: RecognitionResult.BoardRead, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)

    Column(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .border(BorderStroke(2.dp, MaterialTheme.colorScheme.outline), shape),
    ) {
        for (row in 0..7) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                for (column in 0..7) {
                    val square = squareAt(row = row, column = column, orientation = board.orientation)
                    val read = board.squares.getValue(square)
                    val description = squareDescription(square, read.piece)

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(if ((row + column) % 2 == 0) LightSquare else DarkSquare)
                            // The glyph is decoration: a screen reader hears the square once, as words.
                            .clearAndSetSemantics { contentDescription = description },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = pieceGlyph(read.piece),
                            color = PieceInk,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                }
            }
        }
    }
}

/** What a square is, in words a screen reader can say: `e4, white knight`, or `e4, empty`. */
@Composable
private fun squareDescription(square: Square, piece: Piece?): String {
    if (piece == null) {
        return stringResource(R.string.confirm_square_description_empty, square.name)
    }
    val colour = stringResource(colourWord(piece.color))
    val kind = stringResource(kindWord(piece.type))
    return stringResource(R.string.confirm_square_description, square.name, colour, kind)
}

private fun colourWord(color: PieceColor): Int = when (color) {
    PieceColor.WHITE -> R.string.piece_colour_white
    PieceColor.BLACK -> R.string.piece_colour_black
}

private fun kindWord(type: PieceType): Int = when (type) {
    PieceType.KING -> R.string.piece_king
    PieceType.QUEEN -> R.string.piece_queen
    PieceType.ROOK -> R.string.piece_rook
    PieceType.BISHOP -> R.string.piece_bishop
    PieceType.KNIGHT -> R.string.piece_knight
    PieceType.PAWN -> R.string.piece_pawn
}

/** Which way round the board was read, said in the same words the squares are laid out in. */
@Composable
internal fun orientationCaption(orientation: Orientation): String = stringResource(
    when (orientation) {
        Orientation.WHITE_AT_BOTTOM -> R.string.confirm_orientation_white_at_bottom
        Orientation.WHITE_AT_TOP -> R.string.confirm_orientation_white_at_top
    },
)

// A chessboard has its own colours, independent of the app's theme, which is also what keeps the
// pieces legible: White's are outlines and Black's are filled shapes, drawn in the same ink.
private val LightSquare = Color(0xFFF0D9B5)
private val DarkSquare = Color(0xFFB58863)
private val PieceInk = Color(0xFF1A1A1A)
