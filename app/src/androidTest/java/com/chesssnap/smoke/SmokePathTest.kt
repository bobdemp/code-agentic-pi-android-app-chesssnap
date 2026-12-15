package com.chesssnap.smoke

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.camera.CameraState
import com.chesssnap.camera.ScriptedCamera
import com.chesssnap.export.ExportActions
import com.chesssnap.recognition.FakeBoardRecogniser
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.ScriptedBoard
import com.chesssnap.ui.ChessSnapApp
import com.chesssnap.ui.ScriptedGallery
import com.chesssnap.ui.theme.ChessSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole app on a phone, once: a fixture photograph leaves Capture through the gallery seam, the
 * fake Recogniser reads it, its board is accepted, one square is corrected, and both Exports leave
 * through the share sheet carrying exactly what Export showed.
 *
 * This is the smoke path `main` runs on an emulator (issue #12). It runs the app's own composition,
 * [ChessSnapApp], on a real Activity rather than launching [com.chesssnap.MainActivity]: the shipped
 * gallery picker is a system photo picker no test can drive, and reading the fixture photograph with
 * the real Recogniser would make a red smoke path depend on classification accuracy. Both are the app's
 * existing seams, and [ChessSnapApp] is what [com.chesssnap.MainActivity] itself composes, so what runs
 * here is the same path a phone runs: only the two inputs are scripted, and `standInBoard` is set
 * because the scripted board is a stand-in (ADR-0010). The camera is scripted unavailable because this is the gallery route;
 * the live camera is its own hardware-shaped concern (ADR-0008), not this path. The fixture
 * photograph is a real JPEG from the instrumented APK's assets, and the share intent is asserted at
 * [ExportActions]'s boundary to the operating system, where `ExportScreenTest` asserts it too.
 */
@RunWith(AndroidJUnit4::class)
class SmokePathTest {

    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** The app under test's context: what the screens read their strings and files from. */
    private val context = instrumentation.targetContext

    /** Every Intent the app hands to the operating system, so nothing needs a chooser on screen. */
    private val launched = mutableListOf<Intent>()

    private fun string(id: Int): String = context.getString(id)

    private fun string(id: Int, vararg args: String): String = context.getString(id, *args)

    /** A Compose screen is ready when the text it waits for has reached the semantics tree. */
    private fun awaitText(text: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** The one `ACTION_SEND` the share sheet would carry, taken out of the chooser around it. */
    private fun sharedIntent(): Intent = launched.removeAt(0).let { chooser ->
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val shared = checkNotNull(
            IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java),
        )
        assertEquals(Intent.ACTION_SEND, shared.action)
        assertEquals("text/plain", shared.type)
        shared
    }

    @Test
    fun aFixturePhotoBecomesACorrectedPositionAndLeavesThroughTheShareSheet() {
        // A real photograph from the spike's fixture set, put in this APK's assets by the build.
        val fixture = instrumentation.context.assets
            .open("fixtures/01-top-view.jpg")
            .use { it.readBytes() }
        val scan = Scan(fixture)
        // The fake behind the seam: no weights are read, and a Recogniser change cannot break this path.
        val recogniser = FakeBoardRecogniser(ScriptedBoard.initialPosition)
        val gallery = ScriptedGallery(scan)
        val exportActions = ExportActions(context) { intent -> launched += intent }

        compose.setContent {
            ChessSnapTheme {
                ChessSnapApp(
                    recogniser = recogniser,
                    cameraCapture = ScriptedCamera(CameraState.Unavailable),
                    // Scripted rather than read: this board is a stand-in, and Confirm says so.
                    standInBoard = true,
                    galleryPicker = gallery,
                    exportActions = exportActions,
                )
            }
        }

        // Capture: the app is on screen, and the fixture is chosen through the gallery seam.
        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description))
            .assertIsDisplayed()
            .performClick()

        // Confirm: the Scan was read off the main thread, and the fixture really went through the seam.
        awaitText(string(R.string.confirm_orientation_white_at_bottom_label))
        assertEquals(listOf(scan), recogniser.scans)
        assertEquals(1, gallery.picks)
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).performClick()

        // The editor: accept the read, then correct exactly one square — e4 becomes a white knight.
        compose.onNodeWithText(string(R.string.editor_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription("e4, empty").performClick()
        compose.onNodeWithContentDescription(
            string(R.string.editor_palette_piece_description, "white", "knight"),
        ).performClick()
        compose.onNodeWithContentDescription("e4, white knight").assertIsDisplayed()

        // Export: both notations are shown, then each leaves the way the owner sends it.
        compose.onNodeWithContentDescription(string(R.string.editor_export_description)).performClick()
        compose.onNodeWithText(string(R.string.export_title)).assertIsDisplayed()
        compose.onNodeWithText(FEN).assertIsDisplayed()
        compose.onNodeWithText(PGN).performScrollTo().assertIsDisplayed()

        compose.onNodeWithContentDescription(string(R.string.export_share_description, "FEN"))
            .performScrollTo()
            .performClick()
        assertEquals(1, launched.size)
        assertEquals(FEN, sharedIntent().getStringExtra(Intent.EXTRA_TEXT))

        compose.onNodeWithContentDescription(string(R.string.export_share_description, "PGN"))
            .performScrollTo()
            .performClick()
        assertEquals(1, launched.size)
        assertEquals(PGN, sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    private companion object {
        // The initial position with one Correction: a white knight on e4, and no declared field set.
        const val FEN = "rnbqkbnr/pppppppp/8/8/4N3/8/PPPPPPPP/RNBQKBNR w - - 0 1"

        /** The PGN that carries [FEN] with no moves. */
        val PGN = """
            [SetUp "1"]
            [FEN "$FEN"]

            *
        """.trimIndent()
    }
}
