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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.chesssnap.recognition.RecognitionResult

/**
 * The board a Scan was read as: 64 squares, laid out the way the board was read, each one labelled for
 * a screen reader with its name and what stands on it.
 *
 * Confirm normally shows the photo with the grid drawn over it; this is what it falls back to when the
 * Scan's photo cannot be decoded, so a broken photo still leaves the board the owner has to check, and
 * it is what keeps the read announced to a screen reader one square at a time.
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
                            .background(if ((row + column) % 2 == 0) BoardLightSquare else BoardDarkSquare)
                            // The glyph is decoration: a screen reader hears the square once, as words.
                            .clearAndSetSemantics { contentDescription = description },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = pieceGlyph(read.piece),
                            color = BoardPieceInk,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                }
            }
        }
    }
}
