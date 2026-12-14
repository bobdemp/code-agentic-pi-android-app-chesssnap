package com.chesssnap.ui

import com.chesssnap.R
import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The board's artwork: the twelve pieces each wear a sprite of their own, and the two square colours
 * are two different images rather than two shades of one.
 *
 * A piece's sprite is chosen from its colour and its kind, so a Correction that changes one of them
 * changes the picture, and no two pieces can quietly share the wrong one.
 */
class BoardArtTest {

    @Test
    fun `every piece has its own sprite`() {
        val sprites = allPieces().map(::pieceSprite)

        assertEquals(12, sprites.toSet().size, "each piece must have its own sprite")
        assertEquals(12, sprites.map { it.drawable }.toSet().size, "each piece must have its own image")
    }

    @Test
    fun `a sprite names the colour and kind of the piece it is drawn for`() {
        for (piece in allPieces()) {
            val sprite = pieceSprite(piece)

            assertEquals(piece.color, sprite.colour, "$piece wears a sprite of the wrong colour")
            assertEquals(piece.type, sprite.type, "$piece wears a sprite of the wrong kind")
        }
    }

    @Test
    fun `each piece's sprite is the image cut for it`() {
        // The names and the drawables have to agree: swapping two resources would still pass the
        // distinctness test above while every knight wore a bishop's picture.
        assertEquals(R.drawable.piece_white_king, PieceSprite.WHITE_KING.drawable)
        assertEquals(R.drawable.piece_white_queen, PieceSprite.WHITE_QUEEN.drawable)
        assertEquals(R.drawable.piece_white_rook, PieceSprite.WHITE_ROOK.drawable)
        assertEquals(R.drawable.piece_white_bishop, PieceSprite.WHITE_BISHOP.drawable)
        assertEquals(R.drawable.piece_white_knight, PieceSprite.WHITE_KNIGHT.drawable)
        assertEquals(R.drawable.piece_white_pawn, PieceSprite.WHITE_PAWN.drawable)
        assertEquals(R.drawable.piece_black_king, PieceSprite.BLACK_KING.drawable)
        assertEquals(R.drawable.piece_black_queen, PieceSprite.BLACK_QUEEN.drawable)
        assertEquals(R.drawable.piece_black_rook, PieceSprite.BLACK_ROOK.drawable)
        assertEquals(R.drawable.piece_black_bishop, PieceSprite.BLACK_BISHOP.drawable)
        assertEquals(R.drawable.piece_black_knight, PieceSprite.BLACK_KNIGHT.drawable)
        assertEquals(R.drawable.piece_black_pawn, PieceSprite.BLACK_PAWN.drawable)
    }

    @Test
    fun `the light square and the dark square are different artwork`() {
        assertEquals(R.drawable.board_tile_light, boardTile(light = true))
        assertEquals(R.drawable.board_tile_dark, boardTile(light = false))
    }

    @Test
    fun `the checkerboard starts light at the top left and alternates from there`() {
        assertTrue(isLightTile(row = 0, column = 0), "a8 is a light square")
        assertFalse(isLightTile(row = 7, column = 0), "a1 is a dark square")
        assertFalse(isLightTile(row = 0, column = 1), "b8 is a dark square")
        assertTrue(isLightTile(row = 7, column = 7), "h1 is a light square")
    }

    private fun allPieces(): List<Piece> =
        Color.entries.flatMap { colour -> PieceType.entries.map { type -> Piece(colour, type) } }
}
