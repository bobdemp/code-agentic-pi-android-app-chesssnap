package com.chesssnap.recognition

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import org.opencv.core.Mat
import org.opencv.imgcodecs.Imgcodecs

/**
 * The trained corner model, as the Recogniser consults it: four corners of a board and how sure it is.
 *
 * The fixture photographs carry the answer, and the model has to put them where the playing surface is
 * within a corner of its own square — a seed for the grid refinement rather than a pixel-perfect
 * outline. A photograph with no board in it has to be unsure, because that is the case the classical
 * detector is the fallback for (ADR-0019).
 */
class CornerModelTest {

    @Test
    fun `the model places every fixture's corners within an eighth of a square`() {
        DesktopOpenCv.load()
        val corners = CornerModel(SpikeModels.require().corner)
        try {
            for (fixture in SpikeFixtures.all) {
                val image = Imgcodecs.imread(fixture.file.absolutePath)
                try {
                    val predicted = corners.find(image)
                    assertTrue(
                        predicted.confidence.value >= CornerModel.SURE_FROM,
                        "${fixture.name}: the model is unsure (${predicted.confidence}) where a board is",
                    )
                    val expected = SpikeFixtures.recordedQuad(fixture.path)
                    for ((actual, want) in predicted.quad.corners.zip(expected.corners)) {
                        assertTrue(
                            abs(actual.x - want.x) <= CORNER_TOLERANCE && abs(actual.y - want.y) <= CORNER_TOLERANCE,
                            "${fixture.name}: the model placed a corner at $actual, the board's is $want",
                        )
                    }
                } finally {
                    image.release()
                }
            }
        } finally {
            corners.close()
        }
    }

    @Test
    fun `a photograph with no board in it is not one the model is sure about`() {
        DesktopOpenCv.load()
        val corners = CornerModel(SpikeModels.require().corner)
        val table = SpikePhotos.table()
        try {
            val predicted = corners.find(table)
            assertTrue(
                predicted.confidence.value < CornerModel.SURE_FROM,
                "a table was called a board with confidence ${predicted.confidence}",
            )
        } finally {
            table.release()
            corners.close()
        }
    }

    private companion object {
        /** How far a predicted corner may be from the board's own: an eighth of one square. */
        const val CORNER_TOLERANCE = 0.0125f
    }
}
