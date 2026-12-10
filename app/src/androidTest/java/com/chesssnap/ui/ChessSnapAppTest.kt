package com.chesssnap.ui

import androidx.compose.ui.test.assertIsDisplayed

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.recognition.BoardRecogniser
import com.chesssnap.recognition.FakeBoardRecogniser
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.ScriptedBoard
import com.chesssnap.ui.theme.ChessSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Scan→Confirm path, driven the way a screen test should drive it: a [GalleryPicker] hands over a
 * photo and a [FakeBoardRecogniser] answers it, so no platform API is stubbed and no model runs.
 */
@RunWith(AndroidJUnit4::class)
class ChessSnapAppTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int): String = context.getString(id)

    /** A gallery with one photo per pick, and no photo picker behind it. */
    private class ScriptedGallery(vararg photos: Scan) : GalleryPicker {

        private val queued = ArrayDeque(photos.toList())

        var picks = 0
            private set

        override fun pick(onScan: (Scan) -> Unit) {
            picks++
            onScan(queued.removeFirst())
        }
    }

    private fun launchApp(
        recogniser: BoardRecogniser,
        gallery: GalleryPicker = ScriptedGallery(Scan(byteArrayOf(1))),
    ) {
        compose.setContent {
            ChessSnapTheme {
                ChessSnapApp(recogniser = recogniser, galleryPicker = gallery)
            }
        }
    }

    private fun chooseFromGallery() {
        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description)).performClick()
    }

    /** A Scan is read off the main thread, so wait for the screen it lands on. */
    private fun ComposeTestRule.awaitText(text: String) {
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun aPhotoWithNoBoardSaysSoAndOffersRetakeAndChooseAnother() {
        launchApp(FakeBoardRecogniser(RecognitionResult.NoBoardFound))

        chooseFromGallery()

        compose.awaitText(string(R.string.confirm_no_board_message))
        compose.onNodeWithText(string(R.string.confirm_no_board_message)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_retake_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_choose_another_description))
            .assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).assertDoesNotExist()
    }

    @Test
    fun anUnreadableBoardGetsItsOwnMessageAskingForAnotherAngle() {
        launchApp(FakeBoardRecogniser(RecognitionResult.UnreadableBoard))

        chooseFromGallery()

        compose.awaitText(string(R.string.confirm_unreadable_board_message))
        compose.onNodeWithText(string(R.string.confirm_unreadable_board_message)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.confirm_no_board_message)).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.confirm_retake_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_choose_another_description))
            .assertIsDisplayed()
    }

    @Test
    fun aBoardReadShowsTheBoardAndOffersUseBoard() {
        launchApp(FakeBoardRecogniser(ScriptedBoard.initialPosition))

        chooseFromGallery()

        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom))
        compose.onNodeWithContentDescription("a1, white rook").assertIsDisplayed()
        compose.onNodeWithContentDescription("e1, white king").assertIsDisplayed()
        compose.onNodeWithContentDescription("e8, black king").assertIsDisplayed()
        compose.onNodeWithContentDescription("e4, empty").assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_retake_description)).assertIsDisplayed()
    }

    @Test
    fun retakeGoesBackToTheCaptureScreen() {
        launchApp(FakeBoardRecogniser(RecognitionResult.NoBoardFound))
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_no_board_message))

        compose.onNodeWithContentDescription(string(R.string.confirm_retake_description)).performClick()

        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.confirm_no_board_message)).assertDoesNotExist()
    }

    @Test
    fun chooseAnotherReadsThePhotoTheOwnerChoosesNext() {
        val first = Scan(byteArrayOf(1))
        val second = Scan(byteArrayOf(2))
        val recogniser = FakeBoardRecogniser(RecognitionResult.NoBoardFound)
        val gallery = ScriptedGallery(first, second)
        launchApp(recogniser, gallery)
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_no_board_message))

        recogniser.scripted = RecognitionResult.UnreadableBoard
        compose.onNodeWithContentDescription(string(R.string.confirm_choose_another_description)).performClick()

        compose.awaitText(string(R.string.confirm_unreadable_board_message))
        compose.onNodeWithText(string(R.string.confirm_no_board_message)).assertDoesNotExist()
        assertEquals(2, gallery.picks)
        assertEquals(listOf(first, second), recogniser.scans)
    }
}
