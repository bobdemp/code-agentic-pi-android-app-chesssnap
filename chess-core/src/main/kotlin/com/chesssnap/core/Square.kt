package com.chesssnap.core

/**
 * One of the 64 places on the Board, named the way algebraic notation names it (`a1`–`h8`).
 *
 * [file] runs from 0 for `a` to 7 for `h`, and [rank] from 0 for rank 1 to 7 for rank 8.
 */
data class Square(val file: Int, val rank: Int) {
    init {
        require(file in 0..7) { "file must be in 0..7, was $file" }
        require(rank in 0..7) { "rank must be in 0..7, was $rank" }
    }

    /** The square's algebraic name, e.g. `e4`. */
    val name: String
        get() = "${'a' + file}${rank + 1}"

    override fun toString(): String = name

    companion object {
        /** The square that algebraic notation names, e.g. `e4`. */
        fun of(name: String): Square {
            require(name.length == 2 && name[0] in 'a'..'h' && name[1] in '1'..'8') {
                "not an algebraic square: \"$name\""
            }
            return Square(file = name[0] - 'a', rank = name[1] - '1')
        }
    }
}
