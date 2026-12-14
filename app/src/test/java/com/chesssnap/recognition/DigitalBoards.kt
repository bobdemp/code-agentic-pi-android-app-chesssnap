package com.chesssnap.recognition

import java.awt.Color as AwtColor
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

/**
 * The Digital board the report can measure while the owner's screenshots are still to come.
 *
 * It is drawn from the board artwork the app already ships (ADR-0014): two 82x82 tiles on an 8x8 grid,
 * flat and upright, with a light margin around them and no perspective at all. Drawing it here rather
 * than committing a screenshot keeps a third party's board out of the fixture set; when the owner's
 * lichess screenshots join (#42), they are more rows of the same kind in the same report.
 */
internal object DigitalBoards {

    private const val CELL = 82
    private const val MARGIN = 60

    private val artwork: File = File(
        requireNotNull(System.getProperty("board.art.dir")) { "board.art.dir is set by :app's build" },
    ).also { require(it.isDirectory) { "board.art.dir is not a directory: $it" } }

    /** An empty Digital board, as the Scan a gallery screenshot would become. */
    fun empty(): Scan = Scan(renderEmptyBoard())

    private fun renderEmptyBoard(): ByteArray {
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
        } finally {
            drawing.dispose()
        }

        val encoded = ByteArrayOutputStream()
        check(ImageIO.write(image, "jpg", encoded)) { "the Digital board could not be encoded as JPEG" }
        return encoded.toByteArray()
    }
}
