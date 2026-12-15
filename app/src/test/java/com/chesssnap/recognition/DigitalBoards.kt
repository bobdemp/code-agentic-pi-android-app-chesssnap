package com.chesssnap.recognition

import com.chesssnap.core.Position
import com.chesssnap.core.Square
import java.awt.AlphaComposite
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.Color as AwtColor
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

/**
 * The Digital boards the report measures while the owner's screenshots are still to come.
 *
 * They are drawn from the board artwork the app already ships (ADR-0014): two 82x82 tiles on an 8x8
 * grid, flat and upright, with a light margin around them and no perspective at all. Drawing them here
 * rather than committing a screenshot keeps a third party's board out of the fixture set; when the
 * owner's lichess screenshots join (#42), they are more rows of the same kind in the same report.
 *
 * The empty board and the starting position are the two cases the digital path has to be measured on:
 * one where only the board's geometry is read, and one where the pieces have to be named too (ADR-0017).
 */
internal object DigitalBoards {

    private const val CELL = 82
    private const val MARGIN = 60

    private val artwork: File = File(
        requireNotNull(System.getProperty("board.art.dir")) { "board.art.dir is set by :app's build" },
    ).also { require(it.isDirectory) { "board.art.dir is not a directory: $it" } }

    /** An empty Digital board, as the Scan a gallery screenshot would become. */
    fun empty(): Scan = Scan(render(pieces = null))

    /** The starting position on the same board: a flat, upright Digital board with pieces to name. */
    fun startingPosition(): Scan = Scan(render(Position.initial()))

    /** The board drawn with [pieces] on it, or empty when [pieces] is null, as an encoded JPEG. */
    private fun render(pieces: Position?): ByteArray {
        val board = CELL * 8
        val image = BufferedImage(board + MARGIN * 2, board + MARGIN * 2, BufferedImage.TYPE_INT_RGB)
        val drawing = image.createGraphics()
        try {
            drawing.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR,
            )
            drawing.color = AwtColor(240, 240, 240)
            drawing.fillRect(0, 0, image.width, image.height)
            for (row in 0..7) {
                for (column in 0..7) {
                    val tile = if ((row + column) % 2 == 0) "board_tile_light.png" else "board_tile_dark.png"
                    drawing.drawImage(
                        ImageIO.read(File(artwork, tile)),
                        MARGIN + column * CELL,
                        MARGIN + row * CELL,
                        null,
                    )
                }
            }
            if (pieces != null) drawPieces(drawing, pieces)
        } finally {
            drawing.dispose()
        }

        val encoded = ByteArrayOutputStream()
        check(ImageIO.write(image, "jpg", encoded)) { "the Digital board could not be encoded as JPEG" }
        return encoded.toByteArray()
    }

    /** Each piece of [pieces] over its square, the way the app's own editor board draws them. */
    private fun drawPieces(drawing: Graphics2D, pieces: Position) {
        drawing.composite = AlphaComposite.SrcOver
        for (rank in 0..7) {
            for (file in 0..7) {
                val piece = pieces.pieces[Square(file, rank)] ?: continue
                val sprite = "piece_${piece.color.name.lowercase()}_${piece.type.name.lowercase()}.png"
                drawing.drawImage(
                    ImageIO.read(File(artwork, sprite)),
                    MARGIN + file * CELL,
                    MARGIN + (7 - rank) * CELL,
                    null,
                )
            }
        }
    }
}
