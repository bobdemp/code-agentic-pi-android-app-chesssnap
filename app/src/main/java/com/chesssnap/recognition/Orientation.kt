package com.chesssnap.recognition

/**
 * Which way round the Board was read: where White's first rank sits in the picture.
 *
 * A photograph cannot settle it (ADR-0002), so the Recogniser proposes one and the owner can always
 * change it.
 */
enum class Orientation {

    /** White's first rank is along the bottom edge of the picture. */
    WHITE_AT_BOTTOM,

    /** White's first rank is along the top edge of the picture: it was read as Black sees it. */
    WHITE_AT_TOP,
}
