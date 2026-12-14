package com.chesssnap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chesssnap.R

/**
 * The mark on a square the read was unsure about: a dark badge with a light red question mark.
 *
 * Confirm's photo overlay and the editor both point their owner at the squares the Recogniser might
 * have got wrong, and both point with this one badge, so the mark is learned once and means the same
 * thing on the screen that asks "Looks right?" and the screen that puts it right. The square itself
 * says in words that it is unclear, so the glyph is decoration and is never announced on its own.
 */
@Composable
internal fun UnclearSquareMarker(modifier: Modifier = Modifier) {
    Box(modifier = modifier.testTag(UnclearMarkerTag), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.board_unclear_marker),
            color = BoardUnclearInk,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .background(BoardUnclearBadge, CircleShape)
                .border(1.dp, BoardUnclearInk, CircleShape)
                .padding(horizontal = 3.dp, vertical = 1.dp)
                .clearAndSetSemantics {},
        )
    }
}

/**
 * The tag an unclear square's badge carries, so a screen test can count the marks Confirm draws. It
 * is for the tests: the badge itself is decoration, and the square it sits on is what is announced.
 */
internal const val UnclearMarkerTag = "unclear-square-marker"
