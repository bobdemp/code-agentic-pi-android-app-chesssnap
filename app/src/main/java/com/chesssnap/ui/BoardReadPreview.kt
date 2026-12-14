package com.chesssnap.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.chesssnap.recognition.RecognitionResult

/**
 * The board a Scan was read as: 64 squares in the artwork of the board the owner chose (ADR-0014),
 * laid out the way the board was read, each one labelled for a screen reader with its name and what
 * stands on it.
 *
 * Confirm normally shows the photo with the grid drawn over it; this is what it falls back to when the
 * Scan's photo cannot be decoded, so a broken photo still leaves the board the owner has to check, and
 * it is what keeps the read announced to a screen reader one square at a time. The pieces are images,
 * but they are decoration: the square's words are the only thing a screen reader hears.
 */
@Composable
internal fun BoardReadPreview(board: RecognitionResult.BoardRead, modifier: Modifier = Modifier) {
    val shape = BoardFrameShape

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(BoardFrameBrush, shape)
            .border(BorderStroke(1.dp, BoardFrameEdge), shape)
            .padding(BoardFramePadding),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            for (row in 0..7) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    for (column in 0..7) {
                        val square = squareAt(row = row, column = column, orientation = board.orientation)
                        val read = board.squares.getValue(square)
                        // The board a broken photo falls back to is unchanged (Issue #37): it names
                        // each square and its occupant, and the unclear marks belong to the overlay.
                        val description = squareDescription(square, read.piece, unclear = false)

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                // The artwork is decoration: a screen reader hears the square once,
                                // as words.
                                .clearAndSetSemantics { contentDescription = description },
                            contentAlignment = Alignment.Center,
                        ) {
                            BoardTileImage(
                                light = isLightTile(row, column),
                                modifier = Modifier.matchParentSize(),
                            )
                            read.piece?.let { piece ->
                                PieceImage(piece = piece, modifier = Modifier.matchParentSize())
                            }
                        }
                    }
                }
            }
        }
    }
}
