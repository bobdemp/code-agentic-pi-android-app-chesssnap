package com.chesssnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.licence.LicenceNotice
import com.chesssnap.ui.theme.ChessSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Licence notices, shown as the document writes them: headings, the component table, the
 * hand-maintained model section, and a way back.
 */
@RunWith(AndroidJUnit4::class)
class LicenceNoticeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int): String = context.getString(id)

    private val document = """
        # Third-party notices

        Generated from the resolved dependency graph.

        ## Libraries shipped in the app

        | Component | Licence | Source |
        | --- | --- | --- |
        | androidx.camera:camera-core | Apache-2.0 | https://developer.android.com/ |

        ## Model weights and training data

        No model weights ship in this build.

        - whole-board piece detector, RF-DETR fine-tune, Apache-2.0
        - corner model, Apache-2.0
    """.trimIndent()

    private fun showNotice(
        notice: LicenceNotice = LicenceNotice.parse(document),
        onBack: () -> Unit = {},
    ) {
        compose.setContent {
            ChessSnapTheme {
                LicenceNoticeScreen(notice = notice, onBack = onBack)
            }
        }
    }

    @Test
    fun theDocumentIsShownAsWritten() {
        showNotice()

        compose.onNodeWithText(string(R.string.licence_notice_title)).assertIsDisplayed()
        compose.onNodeWithText("Third-party notices").assertIsDisplayed()
        compose.onNodeWithText("Generated from the resolved dependency graph.").assertIsDisplayed()
        compose.onNodeWithText("Libraries shipped in the app").assertIsDisplayed()
        compose.onNodeWithText("Component · Licence · Source").assertIsDisplayed()
        compose.onNodeWithText("androidx.camera:camera-core · Apache-2.0 · https://developer.android.com/")
            .assertIsDisplayed()
        // A component is named with its licence; the version it resolved at is not the notice's business.
        compose.onNodeWithText("androidx.camera:camera-core · 1.7.0 · Apache-2.0 · https://developer.android.com/")
            .assertDoesNotExist()
    }

    @Test
    fun theWayBackIsAnArrowThatAScreenReaderCanName() {
        showNotice()

        compose.onNodeWithContentDescription(string(R.string.licence_notice_back_description)).assertIsDisplayed()
        compose.onNodeWithText("Back").assertDoesNotExist()
    }

    @Test
    fun backClosesTheNotice() {
        var backs = 0
        showNotice(onBack = { backs++ })

        compose.onNodeWithContentDescription(string(R.string.licence_notice_back_description)).performClick()

        assertEquals(1, backs)
    }

    /** The screen's default notice is the committed document, which the build copies into assets. */
    @Test
    fun theNoticeTheAppShipsWithIsTheCommittedDocument() {
        compose.setContent {
            ChessSnapTheme {
                LicenceNoticeScreen(notice = rememberLicenceNotice(), onBack = {})
            }
        }

        compose.onNodeWithText("Third-party notices").assertIsDisplayed()
        compose.onNodeWithText("Libraries shipped in the app").assertIsDisplayed()
    }
}
