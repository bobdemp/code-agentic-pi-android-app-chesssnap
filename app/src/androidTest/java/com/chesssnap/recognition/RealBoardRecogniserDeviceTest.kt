package com.chesssnap.recognition

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.core.Fen
import com.chesssnap.core.Square
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

/**
 * The recogniser as a phone runs it: the app's own `BoardRecogniser`, the Android natives, and the
 * fixture photographs, all on a virtualised phone.
 *
 * This is the repeatability the Issue asks for and the one thing a JVM suite cannot show: that OpenCV's
 * Android build finds the same boards, that ONNX Runtime's Android build reads the same squares, and that
 * the app's wiring reaches them through the seam and nothing else. The per-scan times are recorded rather
 * than asserted tightly — a phone and an emulator are not the same CPU — but the accuracy floors are the
 * spike's measured numbers, as in `RealBoardRecogniserTest`.
 *
 * The weights are committed and the fixtures are a build input (ADR-0010), so this APK is armed by
 * construction: `theApkCarriesTheRecognisersWeights` asserts that at the seam the app uses, and the two
 * pipeline tests below then read for real rather than standing down.
 *
 * The accuracy floors are the fixture rows the whole-board detector measures on the JVM suite (#62), less
 * a square, so a phone is held to the reading the app was measured at.
 */
@RunWith(AndroidJUnit4::class)
class RealBoardRecogniserDeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** The app under test's assets: the recogniser's committed weights. */
    private val appAssets = instrumentation.targetContext.assets

    /** This test APK's assets: the spike's fixture photographs, put there by the build. */
    private val fixtureAssets = instrumentation.context.assets

    @Test
    fun theApkCarriesTheRecognisersWeights() {
        val app = boardRecogniser(appAssets)

        assertFalse(
            "this APK carries no recogniser weights, so every Scan it answers is the scripted board",
            app.standInBoard,
        )
        assertNotEquals("the real recogniser", FakeBoardRecogniser::class, app.recogniser::class)
    }

    @Test
    fun theApkShipsATrainedCornerModelThatIsSureOfABoard() {
        // The model file is in the APK and ONNX Runtime's Android build can run it: the trained model
        // really does place a fixture's board on the device, rather than the app reaching the classical
        // detector by the model failing to load (ADR-0019).
        val model = CornerModel(
            appAssets.open("models/${RecogniserWeights.CORNER_FILE}").use { it.readBytes() },
        )
        val image = Imgcodecs.imdecode(
            MatOfByte(*fixtureAssets.open("fixtures/01-top-view.jpg").use { it.readBytes() }),
            Imgcodecs.IMREAD_COLOR,
        )
        try {
            val prediction = model.find(image)
            assertTrue(
                "the corner model is unsure (${prediction.confidence}) of a fixture board on the device",
                prediction.confidence.value >= CornerModel.SURE_FROM,
            )
        } finally {
            image.release()
            model.close()
        }
    }

    @Test
    fun theAppsOwnRecogniserReadsEveryFixtureBoardAtTheSpikesAccuracy() {
        val manifest = JSONObject(fixtureAssets.open("fixtures/manifest.json").use { it.readBytes().decodeToString() })
        val fixtures = manifest.getJSONArray("fixtures")

        val recogniser = boardRecogniser(appAssets).recogniser
        try {
            // The app's own recogniser, not the stand-in: this is what a Scan in the app goes through.
            assertNotEquals(recogniser::class, FakeBoardRecogniser::class)

            val latencies = mutableListOf<Long>()
            for (index in 0 until fixtures.length()) {
                val fixture = fixtures.getJSONObject(index)
                val path = fixture.getString("file")
                val name = path.substringAfterLast('/')
                val scan = Scan(fixtureAssets.open(path).use { it.readBytes() })

                val started = System.nanoTime()
                val result = recogniser.recognise(scan)
                val millis = (System.nanoTime() - started) / 1_000_000
                latencies += millis

                val read = result as? RecognitionResult.BoardRead
                    ?: throw AssertionError("$name was not read as a board: $result")
                assertEquals("$name squares", 64, read.squares.size)
                assertEquals("$name orientation", Orientation.WHITE_AT_BOTTOM, read.orientation)

                val expected = Fen.parse(fixture.getString("fen"))
                var squares = 0
                var pieces = 0
                var piecesOf = 0
                var empty = 0
                var emptyOf = 0
                for (rank in 0..7) {
                    for (file in 0..7) {
                        val square = Square(file, rank)
                        val want = expected.pieces[square]
                        val got = read.squares.getValue(square).piece
                        if (want == got) squares++
                        if (want == null) {
                            emptyOf++
                            if (got == null) empty++
                        } else {
                            piecesOf++
                            if (want == got) pieces++
                        }
                    }
                }

                val measured = MEASURED.getValue(name)
                assertTrue("$name read $squares squares, the spike measured ${measured.squares}", squares >= measured.squares)
                assertTrue("$name named $pieces of $piecesOf pieces, the spike measured ${measured.pieces}", pieces >= measured.pieces)
                assertTrue("$name read $empty of $emptyOf empty squares, the spike measured ${measured.empty}", empty >= measured.empty)
                println("device: $name $squares/64 squares, $pieces/$piecesOf pieces, $empty/$emptyOf empty, $millis ms")
            }
            println("device: median scan ${latencies.sorted()[latencies.size / 2]} ms")
        } finally {
            closeQuietly(recogniser)
        }
    }

    @Test
    fun theAppTellsAPhotoWithNoBoardFromOneItCannotRead() {
        val recogniser = boardRecogniser(appAssets).recogniser
        try {

            // The table a board stands on: a quarter of the e4 fixture, enlarged to a phone photo's size.
            // The JVM twin of both derivations is `SpikePhotos`, and they are the same recipe.
            val table = Imgcodecs.imdecode(
                MatOfByte(*fixtureAssets.open("fixtures/05-perfil-view-9-e4.jpg").use { it.readBytes() }),
                Imgcodecs.IMREAD_COLOR,
            )
            val side = (minOf(table.width(), table.height()) * 0.25).toInt()
            val corner = table.submat(Rect(0, 0, side, side)).clone()
            val enlarged = Mat()
            Imgproc.resize(corner, enlarged, Size(side * 5.0, side * 5.0))
            assertEquals(RecognitionResult.NoBoardFound, recogniser.recognise(Scan(enlarged.asJpeg())))

            // The board itself, smeared until its squares are gone: the board is there and unreadable.
            val smeared = Mat()
            Imgproc.GaussianBlur(table, smeared, Size(0.0, 0.0), 20.0)
            assertEquals(RecognitionResult.UnreadableBoard, recogniser.recognise(Scan(smeared.asJpeg())))

            smeared.release()
            enlarged.release()
            corner.release()
            table.release()
        } finally {
            closeQuietly(recogniser)
        }
    }

    /** Releases the model sessions a read holds; the fake has none, and neither call is the test's point. */
    private fun closeQuietly(recogniser: BoardRecogniser) {
        (recogniser as? AutoCloseable)?.close()
    }

    private fun Mat.asJpeg(): ByteArray {
        val encoded = MatOfByte()
        try {
            assertTrue("the photo could not be encoded", Imgcodecs.imencode(".jpg", this, encoded))
            return encoded.toArray()
        } finally {
            encoded.release()
        }
    }

    private companion object {
        /**
         * The detector's lowest measured rows, less a square: the floor a phone has to reach too.
         *
         * These are `RealBoardRecogniserTest`'s floors, one per fixture, so the device and the JVM suite
         * hold the same rows. The rows are a range rather than a number: the detector's scores move in the
         * last place with the arithmetic the CPU does, and its queries score near the score floor, so a
         * machine reads a square or two more or fewer (ADR-0021). The floors are therefore the lowest row
         * measured across machines, less a square, and a phone is held to that same low end. The emulator
         * prints its own numbers per board and its median scan beside them, which is the measurement a
         * phone is reported at.
         */
        val MEASURED = mapOf(
            "01-top-view.jpg" to Measured(squares = 47, pieces = 15, empty = 32),
            "02-perfil-view-5-empty.jpg" to Measured(squares = 64, pieces = 0, empty = 64),
            "03-perfil-view-6.jpg" to Measured(squares = 50, pieces = 18, empty = 32),
            "04-perfil-view-8.jpg" to Measured(squares = 49, pieces = 17, empty = 32),
            "05-perfil-view-9-e4.jpg" to Measured(squares = 58, pieces = 26, empty = 32),
            "06-fianchetto.jpg" to Measured(squares = 53, pieces = 22, empty = 30),
        )

        class Measured(val squares: Int, val pieces: Int, val empty: Int)
    }
}
