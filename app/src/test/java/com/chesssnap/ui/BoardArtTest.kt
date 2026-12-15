package com.chesssnap.ui

import com.chesssnap.R
import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The board's artwork: the twelve pieces each wear a sprite of their own, and the two square colours
 * are two different images rather than two shades of one.
 *
 * A piece's sprite is chosen from its colour and its kind, so a Correction that changes one of them
 * changes the picture, and no two pieces can quietly share the wrong one. The two colours are one set
 * of shapes, inked two ways (Issue #51), so "a knight is a knight" is true of the board's picture and
 * not only of its words.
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
    fun `a Black piece is the White one with its light and dark ink swapped`() {
        // Issue #51: the owner saw two sets of pieces, one design drawn for each colour. The set is one
        // set of shapes, and the only thing between the two colours is which way round the light and the
        // dark ink go: White's body is light inside a dark outline, Black's is the same shape the other
        // way round. The picture is what the owner looks at, so this reads the shipped sprites.
        for (type in PieceType.entries) {
            val kind = type.name.lowercase()
            val white = BoardArtwork.image("piece_white_$kind.png")
            val black = BoardArtwork.image("piece_black_$kind.png")

            assertEquals(cell, white.width to white.height, "the White $kind covers a tile's cell")
            assertEquals(cell, black.width to black.height, "the Black $kind covers a tile's cell")
            assertNull(
                firstPixelNotRecoloured(white, black),
                "the Black $kind is not the White $kind with its ink swapped",
            )
        }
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

    /**
     * The first pixel where [black] is not [white]'s silhouette inked the other way round, or null when
     * it is: the same opacity at every coordinate, and every colour channel inverted.
     */
    private fun firstPixelNotRecoloured(white: BufferedImage, black: BufferedImage): String? {
        for (y in 0 until white.height) {
            for (x in 0 until white.width) {
                val light = white.getRGB(x, y)
                val dark = black.getRGB(x, y)
                val sameShape = alphaOf(light) == alphaOf(dark)
                // A transparent pixel is not part of the picture, whatever colour it carries.
                val inkSwapped = alphaOf(light) == 0 || inksOf(light).zip(inksOf(dark)).all { (lightInk, darkInk) ->
                    abs(255 - lightInk - darkInk) <= 1
                }
                if (!sameShape || !inkSwapped) {
                    return "($x, $y) is ${hexOf(light)} in White's and ${hexOf(dark)} in Black's"
                }
            }
        }
        return null
    }

    /**
     * The cell a tile occupies and a sprite covers, so a piece drawn on a square lands where the board
     * places it and no sprite is cut to a different size.
     */
    private val cell: Pair<Int, Int> by lazy {
        BoardArtwork.image("board_tile_light.png").let { it.width to it.height }
    }

    /** A pixel's opacity, out of the ARGB [pixel] `getRGB` answers with. */
    private fun alphaOf(pixel: Int): Int = pixel ushr 24 and 0xFF

    /** A pixel's three colour channels, out of the ARGB [pixel] `getRGB` answers with. */
    private fun inksOf(pixel: Int): List<Int> =
        listOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF)

    private fun hexOf(pixel: Int): String = "#%08X".format(pixel)
}
