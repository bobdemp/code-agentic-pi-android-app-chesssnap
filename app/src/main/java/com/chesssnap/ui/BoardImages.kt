package com.chesssnap.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.chesssnap.core.Piece

/**
 * The board's artwork as the screens draw it: one tile, one piece. Both are decoration, because the
 * square that holds them says its own name in words; keeping the two images here is what stops the
 * editor and the preview of a read from drifting apart about how a board looks (ADR-0014).
 */
@Composable
internal fun BoardTileImage(light: Boolean, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(boardTile(light)),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = modifier,
    )
}

/** One piece's sprite, drawn at [contentScale] so a palette chip can fit it rather than fill it. */
@Composable
internal fun PieceImage(
    piece: Piece,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.FillBounds,
) {
    Image(
        painter = painterResource(pieceSprite(piece).drawable),
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier,
    )
}
