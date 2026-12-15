package com.chesssnap.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.camera.CameraState
import com.chesssnap.camera.ScriptedCamera
import com.chesssnap.recognition.BoardRecogniser
import com.chesssnap.recognition.FakeBoardRecogniser
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.ScriptedBoard
import com.chesssnap.recognition.insetOutline
import com.chesssnap.ui.theme.ChessSnapTheme
import java.io.ByteArrayOutputStream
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

    private fun string(id: Int, vararg args: String): String = context.getString(id, *args)

    private fun launchApp(
        recogniser: BoardRecogniser,
        gallery: GalleryPicker = ScriptedGallery(Scan(byteArrayOf(1))),
        camera: ScriptedCamera = ScriptedCamera(),
        standInBoard: Boolean = false,
    ) {
        compose.setContent {
            ChessSnapTheme {
                ChessSnapApp(
                    recogniser = recogniser,
                    cameraCapture = camera,
                    standInBoard = standInBoard,
                    galleryPicker = gallery,
                )
            }
        }
    }

    private fun chooseFromGallery() {
        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description)).performClick()
    }

    /** A photo held in memory, so the screens that draw it have something to draw. */
    private val photo: Scan by lazy {
        val bitmap: Bitmap = Bitmap.createBitmap(80, 120, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        bitmap.recycle()
        Scan(bytes)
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

        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))
        compose.onNodeWithContentDescription("a1, white rook").assertIsDisplayed()
        compose.onNodeWithContentDescription("e1, white king").assertIsDisplayed()
        compose.onNodeWithContentDescription("e8, black king").assertIsDisplayed()
        compose.onNodeWithContentDescription("e4, empty").assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_retake_description)).assertIsDisplayed()
    }

    @Test
    fun aBuildWithoutWeightsSaysOnConfirmThatItsBoardIsAStandIn() {
        // What the app is told at launch, passed down to the screen where the read is checked.
        launchApp(FakeBoardRecogniser(ScriptedBoard.initialPosition), standInBoard = true)

        chooseFromGallery()

        compose.awaitText(string(R.string.confirm_stand_in_board_notice))
        compose.onNodeWithText(string(R.string.confirm_stand_in_board_notice)).assertIsDisplayed()
    }

    @Test
    fun aBuildWithWeightsDoesNotSayItsBoardIsAStandIn() {
        launchApp(FakeBoardRecogniser(ScriptedBoard.initialPosition), standInBoard = false)

        chooseFromGallery()

        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))
        compose.onNodeWithText(string(R.string.confirm_stand_in_board_notice)).assertDoesNotExist()
    }

    @Test
    fun useBoardOpensTheEditorOnTheBoardThatWasRead() {
        launchApp(FakeBoardRecogniser(ScriptedBoard.initialPosition))
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))

        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).performClick()

        compose.onNodeWithText(string(R.string.editor_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription("a1, white rook").assertIsDisplayed()
        compose.onNodeWithContentDescription("e8, black king").assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.editor_clear_board_description)).assertIsDisplayed()
    }

    @Test
    fun theEditorOpensTheWayRoundConfirmProposedTheBoard() {
        // Read from the Black side: Confirm proposes White at the bottom, and the editor has to agree
        // with the board it handed on, not with the read as it arrived (ADR-0009, ADR-0011).
        val readFromTheBlackSide = ScriptedBoard.of(
            ScriptedBoard.initialPosition.pieces,
            orientation = Orientation.WHITE_AT_TOP,
        )
        launchApp(FakeBoardRecogniser(readFromTheBlackSide))
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))

        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).performClick()

        // Half a turn from the read as it arrived: Black's back rank is now the one named rank 1.
        compose.onNodeWithContentDescription("a1, black rook").assertIsDisplayed()
    }

    @Test
    fun theEditorOpensTheWayRoundConfirmWasTurned() {
        launchApp(FakeBoardRecogniser(ScriptedBoard.initialPosition))
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))

        compose.onNodeWithContentDescription(string(R.string.confirm_orientation_white_at_top_description)).performClick()
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).performClick()

        compose.onNodeWithContentDescription("a1, black rook").assertIsDisplayed()
    }

    @Test
    fun backFromTheEditorReturnsToConfirmWithTheBoardStillOnScreen() {
        launchApp(FakeBoardRecogniser(ScriptedBoard.initialPosition))
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).performClick()

        compose.onNodeWithContentDescription(string(R.string.editor_back_description)).performClick()

        compose.onNodeWithText(string(R.string.confirm_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).assertIsDisplayed()
    }

    @Test
    fun aPhotoTakenWithTheCameraIsReadAndConfirmedJustLikeAGalleryPhoto() {
        val photo = Scan(byteArrayOf(7, 8, 9))
        val recogniser = FakeBoardRecogniser(ScriptedBoard.initialPosition)
        launchApp(recogniser, camera = ScriptedCamera(CameraState.Ready, photo))

        compose.onNodeWithContentDescription(string(R.string.capture_shutter_description)).performClick()

        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))
        assertEquals(listOf(photo), recogniser.scans)
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).assertIsDisplayed()
    }

    @Test
    fun aCameraThatCannotBeUsedLeavesTheGalleryRouteAvailable() {
        launchApp(FakeBoardRecogniser(RecognitionResult.NoBoardFound), camera = ScriptedCamera(CameraState.Unavailable))

        compose.onNodeWithText(string(R.string.capture_camera_unavailable_message)).assertIsDisplayed()

        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_no_board_message))
    }

    @Test
    fun theLicenceNoticeOpensOverCaptureAndBackReturnsToIt() {
        launchApp(FakeBoardRecogniser(RecognitionResult.NoBoardFound))

        compose.onNodeWithContentDescription(string(R.string.licence_notice_action_description)).performClick()

        compose.onNodeWithText("Third-party notices").assertIsDisplayed()
        compose.onNodeWithText("Libraries shipped in the app").assertIsDisplayed()

        compose.onNodeWithContentDescription(string(R.string.licence_notice_back_description)).performClick()

        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description)).assertIsDisplayed()
        compose.onNodeWithText("Third-party notices").assertDoesNotExist()
    }

    @Test
    fun adjustingTheOutlineReadsTheSameScanAgainInsideIt() {
        // The board is not found automatically; the owner drags the outline on (here Read board takes
        // the outline it starts from) and the second read of the same photo finds the board (ADR-0013).
        val recogniser = FakeBoardRecogniser(
            scripted = RecognitionResult.NoBoardFound,
            scriptedInsideOutline = ScriptedBoard.initialPosition,
        )
        launchApp(recogniser, ScriptedGallery(photo))
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_no_board_message))

        compose.onNodeWithContentDescription(string(R.string.confirm_adjust_description)).performClick()
        compose.onNodeWithText(string(R.string.adjust_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.adjust_read_description)).performClick()

        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).assertIsDisplayed()
        assertEquals(1, recogniser.outlines.size)
        assertEquals(insetOutline(0.1f), recogniser.outlines.single().second)
        assertEquals(listOf(photo, photo), recogniser.scans)
    }

    @Test
    fun cancelFromAdjustReturnsToTheBoardThatWasRead() {
        launchApp(
            FakeBoardRecogniser(
                scripted = RecognitionResult.NoBoardFound,
                scriptedInsideOutline = ScriptedBoard.initialPosition,
            ),
            ScriptedGallery(photo),
        )
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_no_board_message))

        compose.onNodeWithContentDescription(string(R.string.confirm_adjust_description)).performClick()
        compose.onNodeWithText(string(R.string.adjust_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.adjust_cancel_description)).performClick()

        compose.onNodeWithText(string(R.string.confirm_no_board_message)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_adjust_description)).assertIsDisplayed()
    }

    @Test
    fun anAdjustedReadThatFailsGivesWayToTheFailureInsteadOfTheAdjustment() {
        // The result is a singleton when it is a failure, so the screen must give way because the read
        // is over — not because the result object is a different one.
        launchApp(
            FakeBoardRecogniser(
                scripted = RecognitionResult.UnreadableBoard,
                scriptedInsideOutline = RecognitionResult.UnreadableBoard,
            ),
            ScriptedGallery(photo),
        )
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_unreadable_board_message))

        compose.onNodeWithContentDescription(string(R.string.confirm_adjust_description)).performClick()
        compose.onNodeWithText(string(R.string.adjust_title)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.adjust_read_description)).performClick()

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(string(R.string.adjust_title)).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(string(R.string.confirm_unreadable_board_message)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.confirm_adjust_description)).assertIsDisplayed()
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
    fun theArrowOnConfirmGoesBackToTheCaptureScreen() {
        launchApp(FakeBoardRecogniser(ScriptedBoard.initialPosition))
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))

        compose.onNodeWithContentDescription(string(R.string.confirm_back_description)).performClick()

        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.confirm_orientation_white_at_bottom_label)).assertDoesNotExist()
    }

    /** The path to the editor: a photo from the gallery, read, and its board accepted. */
    private fun openTheEditor() {
        launchApp(FakeBoardRecogniser(ScriptedBoard.initialPosition))
        chooseFromGallery()
        compose.awaitText(string(R.string.confirm_orientation_white_at_bottom_label))
        compose.onNodeWithContentDescription(string(R.string.confirm_use_board_description)).performClick()
        compose.onNodeWithText(string(R.string.editor_title)).assertIsDisplayed()
    }

    private fun click(description: String) = compose.onNodeWithContentDescription(description).performClick()

    @Test
    fun theSideToMoveControlDeclaresTheSideToMoveAndExportShowsIt() {
        openTheEditor()

        click(string(R.string.editor_side_to_move_black_description))
        compose.onNodeWithText(string(R.string.editor_title)).assertIsDisplayed()

        click(string(R.string.editor_export_description))

        // The side to move is the one declared field the editor still offers, and the untouched
        // fields keep the empty FEN values ADR-0002 gives them.
        compose.onNodeWithText("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b - - 0 1").assertIsDisplayed()
        compose.onNodeWithText(
            """
            [SetUp "1"]
            [FEN "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b - - 0 1"]

            *
            """.trimIndent(),
        ).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun exportOpensOverTheEditorAndBackReturnsToTheBoard() {
        openTheEditor()

        click(string(R.string.editor_export_description))
        compose.onNodeWithText(string(R.string.export_title)).assertIsDisplayed()

        click(string(R.string.export_back_description))

        compose.onNodeWithText(string(R.string.editor_title)).assertIsDisplayed()
    }

    @Test
    fun theLicenceNoticeOpensFromExportAndBackReturnsToIt() {
        openTheEditor()
        click(string(R.string.editor_export_description))

        click(string(R.string.licence_notice_action_description))

        compose.onNodeWithText("Third-party notices").assertIsDisplayed()

        compose.onNodeWithContentDescription(string(R.string.licence_notice_back_description)).performClick()

        compose.onNodeWithText(string(R.string.export_title)).assertIsDisplayed()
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
