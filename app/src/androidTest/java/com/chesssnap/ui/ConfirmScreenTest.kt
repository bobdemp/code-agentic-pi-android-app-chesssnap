package com.chesssnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.recognition.FakeBoardRecogniser
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.ScriptedBoard
import com.chesssnap.ui.theme.ChessSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The three Confirm bodies and what their controls do. Every result comes out of the fake recogniser,
 * so the screen is exercised exactly as the Scan→Confirm path exercises it.
 */
@RunWith(AndroidJUnit4::class)
class ConfirmScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int): String = context.getString(id)

    /** The result a Scan produces: the screen never sees a result that a recogniser could not return. */
    private fun recognised(result: RecognitionResult): RecognitionResult =
        FakeBoardRecogniser(result).recognise(Scan(byteArrayOf(1, 2, 3)))

    private fun showConfirm(
        result: RecognitionResult,
        onUseBoard: (RecognitionResult.BoardRead) -> Unit = {},
        onRetake: () -> Unit = {},
        onChooseAnother: () -> Unit = {},
    ) {
        compose.setContent {
            ChessSnapTheme {
                ConfirmScreen(
                    result = result,
                    onUseBoard = onUseBoard,
                    onRetake = onRetake,
                    onChooseAnother = onChooseAnother,
                )
            }
        }
    }

    private fun click(id: Int) {
        compose.onNodeWithContentDescription(string(id)).performClick()
    }

    @Test
    fun useBoardHandsOnTheBoardThatWasRead() {
        val boardRead = recognised(ScriptedBoard.initialPosition)
        var used: RecognitionResult.BoardRead? = null
        showConfirm(boardRead, onUseBoard = { used = it })

        click(R.string.confirm_use_board_description)

        assertEquals(boardRead, used)
    }

    @Test
    fun retakeAsksForAnotherPhoto() {
        var retakes = 0
        showConfirm(recognised(RecognitionResult.NoBoardFound), onRetake = { retakes++ })

        click(R.string.confirm_retake_description)

        assertEquals(1, retakes)
    }

    @Test
    fun chooseAnotherAsksForAnotherPhoto() {
        var choseAnother = 0
        showConfirm(recognised(RecognitionResult.UnreadableBoard), onChooseAnother = { choseAnother++ })

        click(R.string.confirm_choose_another_description)

        assertEquals(1, choseAnother)
    }

    @Test
    fun aSquareIsAnnouncedOnceAsWordsNotAsAGlyph() {
        showConfirm(recognised(ScriptedBoard.initialPosition))

        compose.onNodeWithContentDescription("a8, black rook").assertIsDisplayed()
        compose.onNodeWithText("♜").assertDoesNotExist()
    }

    @Test
    fun aBoardReadAsWhiteAtTheTopIsShownWithWhiteFirstRankAtTheTop() {
        showConfirm(recognised(ScriptedBoard.of(emptyMap(), orientation = Orientation.WHITE_AT_TOP)))

        compose.onNodeWithText(string(R.string.confirm_orientation_white_at_top)).assertIsDisplayed()
        compose.onNodeWithContentDescription("h1, empty").assertIsDisplayed()
        compose.onNodeWithContentDescription("a8, empty").assertIsDisplayed()
    }
}
