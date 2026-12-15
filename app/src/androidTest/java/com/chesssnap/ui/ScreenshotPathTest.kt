package com.chesssnap.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.camera.CameraState
import com.chesssnap.camera.ScriptedCamera
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.boardRecogniser
import com.chesssnap.ui.theme.ChessSnapTheme
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A screenshot of a flat, upright board, read by the app's own Recogniser, in one action from the
 * gallery: Issue #41's acceptance, end to end on a phone (ADR-0017).
 *
 * The screenshot is drawn from the board artwork the app ships, the way the fixture near the seam is, so
 * no third party's board or screenshot enters the repository. The gallery is scripted — the system photo
 * picker is no test's to drive — and the rest is the app: the armed real Recogniser behind the seam,
 * Confirm, the editor and Export. Nothing between them branches on which path the Recogniser took, which
 * is what makes a screenshot land on the photograph's own screens.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotPathTest {

    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val context = instrumentation.targetContext

    private fun string(id: Int): String = context.getString(id)

    /** A Compose screen is ready when the text it waits for has reached the semantics tree. */
    private fun awaitText(text: String) {
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun aScreenshotIsReadInOneTapAndReachesConfirmTheEditorAndExport() {
        val app = boardRecogniser(context.assets)
        assertFalse(
            "this APK carries no recogniser weights, so a screenshot would be read by the fake",
            app.standInBoard,
        )
        val screenshot = screenshot()
        val gallery = ScriptedGallery(screenshot)

        compose.setContent {
            ChessSnapTheme {
                ChessSnapApp(
                    recogniser = app.recogniser,
                    cameraCapture = ScriptedCamera(CameraState.Unavailable),
                    standInBoard = app.standInBoard,
                    galleryPicker = gallery,
                )
            }
        }

        // One action from the gallery: the one tap, and no corner to place.
        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description)).performClick()

        // The same Confirm screen a photograph lands on, with the board it read.
        awaitText(string(R.string.confirm_orientation_white_at_bottom_label))
        assertEquals(1, gallery.picks)
        compose.onNodeWithContentDescription("a1, empty").assertIsDisplayed()
        compose.onNodeWithContentDescription("e8, empty").assertIsDisplayed()

        // The same editor, and the same Export: the FEN of the Position the screenshot holds.
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).performClick()
        compose.onNodeWithText(string(R.string.editor_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription("e4, empty").assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.editor_export_description)).performClick()
        compose.onNodeWithText(string(R.string.export_title)).assertIsDisplayed()
        compose.onNodeWithText(FEN).assertIsDisplayed()
    }

    /**
     * The screenshot: the app's own two tiles on an eight-by-eight grid with a light margin around
     * them — flat, upright and exactly eight by eight, as a screenshot of a digital board arrives.
     */
    private fun screenshot(): Scan {
        val light = BitmapFactory.decodeResource(context.resources, R.drawable.board_tile_light)
        val dark = BitmapFactory.decodeResource(context.resources, R.drawable.board_tile_dark)
        val cell = light.width
        val margin = 60
        val board = cell * 8
        val image = Bitmap.createBitmap(board + margin * 2, board + margin * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(Color.rgb(240, 240, 240))
        for (row in 0..7) {
            for (col in 0..7) {
                val tile = if ((row + col) % 2 == 0) light else dark
                canvas.drawBitmap(tile, (margin + col * cell).toFloat(), (margin + row * cell).toFloat(), null)
            }
        }
        val encoded = ByteArrayOutputStream()
        check(image.compress(Bitmap.CompressFormat.JPEG, 95, encoded)) { "the screenshot could not be encoded" }
        return Scan(encoded.toByteArray())
    }

    private companion object {
        /** The empty Position the drawn screenshot holds, as Export writes it. */
        const val FEN = "8/8/8/8/8/8/8/8 w - - 0 1"
    }
}
