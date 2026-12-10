package com.chesssnap.recognition

import com.chesssnap.core.Position
import com.chesssnap.core.Fen
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * The spike's fixture boards, as the recogniser's tests read them.
 *
 * The photographs, their expected positions and the recorded run all come from `tools/recogniser-spike`,
 * resolved from the `spike.dir` system property `:app` sets, so no photograph is committed twice. The
 * recorded quads are the spike's own readings of the same photos: comparing against them is what says
 * the port still finds the board where the pipeline that was measured found it.
 */
internal object SpikeFixtures {

    val directory: File = File(
        requireNotNull(System.getProperty("spike.dir")) { "spike.dir is set by :app's build" },
    )

    /** Every fixture: the photo's path within the spike directory and the Position it holds. */
    val all: List<Fixture> by lazy {
        val fixtures = JSONObject(File(directory, "manifest.json").readText()).getJSONArray("fixtures")
        (0 until fixtures.length()).map { index ->
            val fixture = fixtures.getJSONObject(index)
            val path = fixture.getString("file")
            Fixture(
                path = path,
                file = File(directory, path),
                expected = Fen.parse(fixture.getString("fen")),
            )
        }
    }

    /** The quad the spike's recorded run detected in the photo at [path], in photo fractions. */
    fun recordedQuad(path: String): BoardQuad {
        val recorded = recordFor(path).getJSONArray("detected_quad")
        fun point(index: Int): PhotoPoint {
            val pair = recorded.getJSONArray(index)
            return PhotoPoint(pair.getDouble(0).toFloat(), pair.getDouble(1).toFloat())
        }
        return BoardQuad(
            topLeft = point(0),
            topRight = point(1),
            bottomRight = point(2),
            bottomLeft = point(3),
        )
    }

    /** The squares the spike's recorded run read for the photo at [path], with zochess's classifier. */
    fun recordedSquares(path: String): Map<String, Pair<String?, Float>> {
        val squares = recordFor(path)
            .getJSONObject("candidates").getJSONObject("zochess").getJSONObject("squares")
        return squares.keys().asSequence().associateWith { square ->
            val entry = squares.getJSONObject(square)
            val piece = if (entry.isNull("piece")) null else entry.getString("piece")
            piece to entry.getDouble("confidence").toFloat()
        }
    }

    private fun recordFor(path: String): JSONObject {
        val recorded = JSONObject(File(directory, "predictions.json").readText()).getJSONArray("fixtures")
        return (0 until recorded.length())
            .map { recorded.getJSONObject(it) }
            .first { it.getString("file") == path }
    }

    data class Fixture(val path: String, val file: File, val expected: Position) {

        /** The fixture's name without its directory: what a test names it by. */
        val name: String get() = file.name
    }
}

/**
 * The recogniser's weights, when this checkout has them.
 *
 * They are never committed (ADR-0010), so a checkout without them still builds and still runs the rest
 * of the recogniser's tests; the ones that need a model say so and stand down, exactly as
 * `SpikeHarnessTest` does without a recorded run.
 */
internal object SpikeModels {

    private val directory = File(SpikeFixtures.directory, "models")

    val weights: RecogniserWeights? by lazy {
        val piece = File(directory, RecogniserWeights.PIECE_FILE)
        val occupancy = File(directory, RecogniserWeights.OCCUPANCY_FILE)
        if (!piece.isFile || !occupancy.isFile) {
            null
        } else {
            RecogniserWeights(piece = piece.readBytes(), occupancy = occupancy.readBytes())
        }
    }

    val reason: String
        get() = "the recogniser's weights are not in $directory: run tools/recogniser-spike/fetch_models.sh " +
            "and export_occupancy_onnx.py to read a photo"

    /** The weights, or the test stands down with [reason]. */
    fun require(): RecogniserWeights {
        val weights = weights
        org.junit.jupiter.api.Assumptions.assumeTrue(weights != null, reason)
        return weights!!
    }
}
