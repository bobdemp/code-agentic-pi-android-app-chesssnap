package com.chesssnap.editor

import com.chesssnap.core.Square

/**
 * The squares Position details offers as an en passant target.
 *
 * The target is the square a pawn crossing it could be captured on, and a pawn only ever crosses the
 * third or the sixth rank: White's double push takes it past the third rank, Black's past the sixth.
 * Those two ranks are therefore the only sixteen squares a target can stand on, and they are the only
 * ones the form offers — a dropdown of all 64 would invite the owner to state something no game can
 * show, which is the kind of claim the declared fields exist to avoid (ADR-0002).
 *
 * The target itself is still read from nothing: no photograph shows one, so `none` is the default and
 * the owner says otherwise.
 */
object EnPassantTargets {

    private val CROSSED_RANKS = listOf(2, 5)

    /** The sixteen candidate squares, in reading order: rank 3 from file a to h, then rank 6. */
    val squares: List<Square> = CROSSED_RANKS.flatMap { rank -> (0..7).map { file -> Square(file, rank) } }
}
