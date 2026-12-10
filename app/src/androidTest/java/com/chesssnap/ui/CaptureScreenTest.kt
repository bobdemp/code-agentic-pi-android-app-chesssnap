package com.chesssnap.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.camera.CameraState
import com.chesssnap.ui.theme.ChessSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Capture in each camera state, with the camera's state scripted: the screen never sees a camera it
 * could not get from [com.chesssnap.camera.CameraCapture].
 */
@RunWith(AndroidJUnit4::class)
class CaptureScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int): String = context.getString(id)

    private fun showCapture(
        cameraState: CameraState,
        onShutter: () -> Unit = {},
        onTurnOnCamera: () -> Unit = {},
        onOpenSettings: () -> Unit = {},
        onChoosePhoto: () -> Unit = {},
        onShowLicenceNotice: () -> Unit = {},
    ) {
        compose.setContent {
            ChessSnapTheme {
                CaptureScreen(
                    cameraState = cameraState,
                    preview = {},
                    onShutter = onShutter,
                    onTurnOnCamera = onTurnOnCamera,
                    onOpenSettings = onOpenSettings,
                    onChoosePhoto = onChoosePhoto,
                    onShowLicenceNotice = onShowLicenceNotice,
                )
            }
        }
    }

    private fun click(id: Int) {
        compose.onNodeWithContentDescription(string(id)).performClick()
    }

    @Test
    fun theShutterTakesAPhotoWhenTheCameraIsReady() {
        var photos = 0
        showCapture(CameraState.Ready, onShutter = { photos++ })

        click(R.string.capture_shutter_description)

        assertEquals(1, photos)
    }

    @Test
    fun theShutterIsOffWhileTheCameraCannotTakeAPhoto() {
        var cameraState by mutableStateOf<CameraState>(CameraState.NotYetAsked)
        compose.setContent {
            ChessSnapTheme {
                CaptureScreen(
                    cameraState = cameraState,
                    preview = {},
                    onShutter = {},
                    onTurnOnCamera = {},
                    onOpenSettings = {},
                    onChoosePhoto = {},
                    onShowLicenceNotice = {},
                )
            }
        }

        for (state in listOf(
            CameraState.NotYetAsked,
            CameraState.Denied,
            CameraState.Unavailable,
            CameraState.Working,
        )) {
            cameraState = state
            compose.onNodeWithContentDescription(string(R.string.capture_shutter_description))
                .assertIsNotEnabled()
        }
    }

    @Test
    fun aCameraThatHasNotBeenAskedForCanBeTurnedOn() {
        var asks = 0
        showCapture(CameraState.NotYetAsked, onTurnOnCamera = { asks++ })

        compose.onNodeWithText(string(R.string.capture_camera_not_asked_message)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.capture_turn_on_camera_description))
            .assertIsDisplayed()
            .performClick()
        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description))
            .assertIsDisplayed()
            .assertIsEnabled()

        assertEquals(1, asks)
    }

    @Test
    fun aRefusedCameraPermissionIsExplainedAndOffersSettings() {
        var settings = 0
        showCapture(CameraState.Denied, onOpenSettings = { settings++ })

        compose.onNodeWithText(string(R.string.capture_camera_denied_message)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.capture_open_settings_description))
            .assertIsDisplayed()
            .performClick()
        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description))
            .assertIsDisplayed()
            .assertIsEnabled()

        assertEquals(1, settings)
    }

    @Test
    fun anUnavailableCameraIsExplainedAndLeavesTheGalleryRouteUsable() {
        var asked = 0
        showCapture(CameraState.Unavailable, onChoosePhoto = { asked++ })

        compose.onNodeWithText(string(R.string.capture_camera_unavailable_message)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.capture_open_settings_description))
            .assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description)).performClick()

        assertEquals(1, asked)
    }

    @Test
    fun whileThePhotoIsBeingTakenThePreviewSaysItIsWorking() {
        showCapture(CameraState.Working)

        compose.onNodeWithContentDescription(string(R.string.capture_preview_working_description))
            .assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.capture_preview_ready_description))
            .assertDoesNotExist()
    }

    @Test
    fun thePreviewSaysWhichCameraStateItIsShowing() {
        showCapture(CameraState.Ready)

        compose.onNodeWithContentDescription(string(R.string.capture_preview_ready_description))
            .assertIsDisplayed()
        compose.onNodeWithText(string(R.string.capture_guidance)).assertIsDisplayed()
    }

    @Test
    fun everyCaptureControlIsLabelledForAScreenReader() {
        showCapture(CameraState.Ready)

        compose.onNodeWithContentDescription(string(R.string.capture_preview_ready_description))
            .assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.capture_shutter_description))
            .assertIsDisplayed()
            .assertIsEnabled()
        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description))
            .assertIsDisplayed()
    }

    @Test
    fun theLicenceNoticesAffordanceIsOnScreenAndLabelled() {
        var opened = 0
        showCapture(CameraState.Ready, onShowLicenceNotice = { opened++ })

        compose.onNodeWithContentDescription(string(R.string.licence_notice_action_description)).performClick()

        assertEquals(1, opened)
    }
}
