package com.chesssnap.ui

import androidx.compose.ui.graphics.Color

// A chessboard has its own colours, independent of the app's theme, which is also what keeps the
// pieces legible: White's are outlines and Black's are filled shapes, drawn in the same ink. The editor
// and the preview of a read that cannot be photographed both draw the same board.
internal val BoardLightSquare = Color(0xFFF0D9B5)
internal val BoardDarkSquare = Color(0xFFB58863)
internal val BoardPieceInk = Color(0xFF1A1A1A)

/** The mark on a square the read was unsure about: visible on a light square and on a dark one. */
internal val BoardUnclearInk = Color(0xFFD32F2F)

/** The board's outline drawn over the photo: a dark underlay and a light line, so it shows on both. */
internal val BoardOutlineUnderlay = Color(0xCC000000)
internal val BoardOutlineInk = Color(0xFFFFC107)
