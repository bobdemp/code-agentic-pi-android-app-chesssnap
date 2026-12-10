package com.chesssnap.core

/**
 * The PGN export: a Position carried in its tags with no moves at all.
 *
 * The payload is exactly `[SetUp "1"]`, the `[FEN "…"]` tag whose value matches [Fen.format]
 * byte for byte, a blank line and the result `*`. Nothing here writes a file or inspects a game:
 * a Position has no move history to write.
 */
object Pgn {

    /** The PGN of [position]: its position in tags, no moves, result `*`. */
    fun format(position: Position): String = buildString {
        append("[SetUp \"1\"]")
        append('\n')
        append("[FEN \"")
        append(Fen.format(position))
        append("\"]")
        append('\n')
        append('\n')
        append('*')
    }
}
