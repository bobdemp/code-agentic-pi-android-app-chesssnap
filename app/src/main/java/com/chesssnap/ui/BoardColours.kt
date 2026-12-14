package com.chesssnap.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// The squares and the pieces are artwork cut from the reference board (ADR-0014), so this file is
// only what is drawn around them: the frame that holds the board, its coordinates, and the marks the
// app puts on a square. Everything here keeps the board legible on a photograph and in the editor.

/** The board's surround: the reference's deep blue-teal frame, shaded from its lit top to its foot. */
internal val BoardFrameTop = Color(0xFF0E4A60)
internal val BoardFrameBottom = Color(0xFF001E28)
internal val BoardFrameEdge = Color(0xFF1E6C86)
internal val BoardFrameShape = RoundedCornerShape(18.dp)
internal val BoardFramePadding = 8.dp
internal val BoardFrameBrush = Brush.verticalGradient(listOf(BoardFrameTop, BoardFrameBottom))

/** The file and rank labels: the reference board's bright cyan, repeated around all four sides. */
internal val BoardCoordinateInk = Color(0xFF2FC3EF)

/**
 * The selected square's border. A light tile needs a dark blue to be seen and a dark one a bright
 * cyan: one colour cannot have enough contrast on both, so each tile gets the one it needs.
 */
internal val BoardSelectionOnLight = Color(0xFF12627E)
internal val BoardSelectionOnDark = Color(0xFF63D6F5)

/** The mark on a square the read was unsure about: a dark badge with a light red question mark. */
internal val BoardUnclearBadge = Color(0xFF2B1210)
internal val BoardUnclearInk = Color(0xFFFF8A80)

/** The board's outline drawn over the photo: a dark underlay and a light line, so it shows on both. */
internal val BoardOutlineUnderlay = Color(0xCC000000)
internal val BoardOutlineInk = Color(0xFFFFC107)
