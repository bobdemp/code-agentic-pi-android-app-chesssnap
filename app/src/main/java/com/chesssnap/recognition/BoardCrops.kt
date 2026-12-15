package com.chesssnap.recognition

import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * Where the 64 square crops of a read come from.
 *
 * The Recogniser reads a board two ways (ADR-0017), and the crops are the whole of the difference: a
 * photographed board is warped onto the canvas first, so its crops follow the perspective the photo
 * shows (ADR-0010), while a board seen square-on has its own cells cut from the picture
 * ([DigitalBoardCells]). Everything after the crops — the occupancy stage, the piece classifier, the
 * Confidence of a square and the Board Read they make — is the same on both paths.
 */
internal interface BoardCrops : AutoCloseable {

    /** The two-by-two squares the occupancy classifier reads, starting half a square before ([row], [col]). */
    fun occupancyCrop(row: Int, col: Int): Mat

    /** The one square the piece classifier reads for ([row], [col]). */
    fun pieceCrop(row: Int, col: Int): Mat
}

/**
 * A photographed board: the picture warped onto [BoardGeometry.CANVAS], and the crops the spike measured
 * on it.
 *
 * The warp is what corrects the perspective of a board seen at an angle, and the [tilt] it is read at is
 * what lets a piece crop reach above its square for a piece that rises over it — the overlap handling a
 * board seen square-on never needs.
 */
internal class WarpedBoardCells(image: Mat, quad: PixelQuad, private val tilt: Double) : BoardCrops {

    private val warp: Mat = BoardGeometry.warpBoard(image, quad)
    private val rgb: Mat = rgbOf(warp)

    override fun occupancyCrop(row: Int, col: Int): Mat = BoardGeometry.occupancyCrop(rgb, row, col)

    override fun pieceCrop(row: Int, col: Int): Mat = BoardGeometry.pieceCrop(rgb, row, col, tilt)

    override fun close() {
        rgb.release()
        warp.release()
    }
}

/**
 * [image], a BGR picture, as the RGB pixels both classifiers are fed.
 *
 * The conversion is made once per read rather than once per crop: a read asks for 96 crops.
 */
internal fun rgbOf(image: Mat): Mat = Mat().also { Imgproc.cvtColor(image, it, Imgproc.COLOR_BGR2RGB) }
