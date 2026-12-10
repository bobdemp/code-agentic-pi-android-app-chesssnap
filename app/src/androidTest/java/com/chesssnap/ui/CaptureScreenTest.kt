package com.chesssnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.ui.theme.ChessSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int): String = context.getString(id)

    @Test
    fun theGalleryAffordanceAsksTheHostForAPhoto() {
        var asked = 0
        compose.setContent {
            ChessSnapTheme {
                CaptureScreen(onChoosePhoto = { asked++ })
            }
        }

        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description)).performClick()

        assertEquals(1, asked)
    }

    @Test
    fun theShutterIsALabelledControlWhileTheCameraIsStillToCome() {
        compose.setContent {
            ChessSnapTheme {
                CaptureScreen(onChoosePhoto = {})
            }
        }

        compose.onNodeWithContentDescription(string(R.string.capture_shutter_description)).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.capture_gallery_description)).assertIsDisplayed()
    }
}
