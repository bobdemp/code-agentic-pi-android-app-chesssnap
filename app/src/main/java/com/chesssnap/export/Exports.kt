package com.chesssnap.export

import com.chesssnap.core.Fen
import com.chesssnap.core.Pgn
import com.chesssnap.core.Position

/** The two notations the app exports: both are always offered, and neither is needed to reach the other. */
enum class Notation {
    FEN,
    PGN,
}

/**
 * One notation of one Position: [text] is the whole payload, never a shortened copy of one.
 *
 * The same value is what Export displays, what the clipboard receives and what the share sheet
 * carries, so "the payload that leaves is byte-for-byte what was shown" is a property of the type
 * rather than a promise two screens have to keep.
 */
data class ExportPayload(val notation: Notation, val text: String)

/**
 * What one Position exports as: its FEN and its PGN, in the order Export shows them.
 *
 * The formats themselves live in `:chess-core`, where they are tested on the JVM; this only says
 * that both notations belong to every Position, including an Illegal one. A Position that could not
 * have arisen in a real game is still its owner's to export (ADR-0002), so nothing here refuses.
 */
object Exports {

    /** [position] in both notations, FEN first. */
    fun of(position: Position): List<ExportPayload> = listOf(
        ExportPayload(Notation.FEN, Fen.format(position)),
        ExportPayload(Notation.PGN, Pgn.format(position)),
    )
}
