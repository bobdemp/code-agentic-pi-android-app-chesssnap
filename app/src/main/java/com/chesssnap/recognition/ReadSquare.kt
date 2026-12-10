package com.chesssnap.recognition

import com.chesssnap.core.Piece

/**
 * How sure the Recogniser is about one square: `0` is a guess and `1` is certain.
 *
 * A Confidence never gates anything on its own (see `app/CONTEXT.md`): it points the owner at the
 * squares most likely to be wrong.
 */
@JvmInline
value class Confidence(val value: Float) {

    init {
        require(value in 0f..1f) { "a Confidence is between 0 and 1, was $value" }
    }
}

/**
 * One of the 64 squares a Board Read read: the piece standing there (or none, [piece] is `null`) and
 * how sure the read is.
 */
data class ReadSquare(val piece: Piece?, val confidence: Confidence)
