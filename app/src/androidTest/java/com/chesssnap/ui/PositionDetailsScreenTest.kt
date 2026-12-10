package com.chesssnap.ui

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.core.CastlingRight
import com.chesssnap.core.Color
import com.chesssnap.core.Fen
import com.chesssnap.core.Position
import com.chesssnap.core.Square
import com.chesssnap.ui.theme.ChessSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Position details, as its owner states it: the five declared fields, each editable here and nowhere a
 * photograph could reach, and an Illegal Position advised about without Done ever going away.
 *
 * The Position is held the way the app holds it — outside the screen — so every test can read back the
 * Position the FEN and PGN will carry after the declarations it just made. The form is taller than a
 * phone, so a control is scrolled to before it is touched: the screen scrolls rather than hiding a
 * field.
 */
@RunWith(AndroidJUnit4::class)
class PositionDetailsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var position: MutableState<Position>

    private fun string(id: Int): String = context.getString(id)

    private fun string(id: Int, vararg args: String): String = context.getString(id, *args)

    private fun show(start: Position = Position.initial(), onDone: () -> Unit = {}) {
        compose.setContent {
            position = remember { mutableStateOf(start) }
            ChessSnapTheme {
                PositionDetailsScreen(
                    position = position.value,
                    onPositionChange = { position.value = it },
                    onDone = onDone,
                )
            }
        }
    }

    private fun state(): Position = position.value

    private fun described(description: String) = compose.onNodeWithContentDescription(description)

    private fun click(description: String) = described(description).performScrollTo().performClick()

    /** The control is on screen, whole: the form scrolls rather than cutting a field off. */
    private fun shown(description: String) = described(description).performScrollTo().assertIsDisplayed()

    private fun typed(description: String, text: String) {
        described(description).performScrollTo().performTextClearance()
        described(description).performTextInput(text)
    }

    /** The side to move, the castling rights and the en passant target, named as the screen names them. */
    private fun sideToMove(colour: String): String =
        string(R.string.position_details_side_to_move_description, colour)

    private fun castling(label: Int): String =
        string(R.string.position_details_castling_description, string(label))

    private fun enPassantTarget(target: String): String =
        string(R.string.position_details_en_passant_change_description, target)

    @Test
    fun everyDeclaredFieldStartsAtTheEmptyFenValues() {
        show()

        shown(sideToMove(string(R.string.position_details_white_label))).assertIsSelected()
        described(sideToMove(string(R.string.position_details_black_label))).assertIsNotSelected()
        shown(castling(R.string.position_details_white_king_side_label)).assertIsOff()
        shown(castling(R.string.position_details_white_queen_side_label)).assertIsOff()
        shown(castling(R.string.position_details_black_king_side_label)).assertIsOff()
        shown(castling(R.string.position_details_black_queen_side_label)).assertIsOff()
        shown(string(R.string.position_details_en_passant_none_description)).assertIsSelected()

        // The two counters are the empty FEN values, 0 and 1, and not a guess at the game's move number.
        compose.onNodeWithText("0").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("1").performScrollTo().assertIsDisplayed()

        assertEquals(Position.initial(), state())
    }

    @Test
    fun choosingBlackMakesBlackTheSideToMove() {
        show()

        click(sideToMove(string(R.string.position_details_black_label)))

        assertEquals(Color.BLACK, state().sideToMove)
        shown(sideToMove(string(R.string.position_details_black_label))).assertIsSelected()
        described(sideToMove(string(R.string.position_details_white_label))).assertIsNotSelected()
    }

    @Test
    fun eachCastlingRightIsGrantedAndWithdrawnOnItsOwn() {
        show()

        click(castling(R.string.position_details_white_queen_side_label))
        assertEquals(setOf(CastlingRight.WHITE_QUEEN_SIDE), state().castlingRights)
        shown(castling(R.string.position_details_white_queen_side_label)).assertIsOn()

        click(castling(R.string.position_details_black_king_side_label))
        assertEquals(
            setOf(CastlingRight.WHITE_QUEEN_SIDE, CastlingRight.BLACK_KING_SIDE),
            state().castlingRights,
        )

        click(castling(R.string.position_details_white_queen_side_label))
        assertEquals(setOf(CastlingRight.BLACK_KING_SIDE), state().castlingRights)
        shown(castling(R.string.position_details_white_queen_side_label)).assertIsOff()
    }

    @Test
    fun theEnPassantTargetIsOneSquareOrNone() {
        show()

        click(enPassantTarget(string(R.string.position_details_en_passant_none_label)))
        click(string(R.string.position_details_en_passant_square_description, "e3"))

        assertEquals(Square.of("e3"), state().enPassantTarget)
        shown(enPassantTarget("e3")).assertIsDisplayed()

        click(string(R.string.position_details_en_passant_none_description))

        assertNull(state().enPassantTarget)
        shown(string(R.string.position_details_en_passant_none_description)).assertIsSelected()
    }

    @Test
    fun theOnlySquaresAPawnCrossesAreOfferedAsTargets() {
        show()

        click(enPassantTarget(string(R.string.position_details_en_passant_none_label)))

        for (square in listOf("a3", "h3", "a6", "h6")) {
            described(string(R.string.position_details_en_passant_square_description, square)).assertExists()
        }
        // A square no pawn ever crosses is not on the menu: a target there is a position no game reaches.
        described(string(R.string.position_details_en_passant_square_description, "e4")).assertDoesNotExist()
    }

    @Test
    fun theMoveCountersAreTypedAndDeclared() {
        show()

        typed(string(R.string.position_details_halfmove_clock_description), "34")
        assertEquals(34, state().halfmoveClock)

        typed(string(R.string.position_details_fullmove_number_description), "12")
        assertEquals(12, state().fullmoveNumber)
    }

    @Test
    fun aCounterThePositionCannotHoldIsNotDeclared() {
        show()

        // Empty while a digit is being replaced, and 0 is below the fullmove number's floor: both are
        // text the field may hold, and neither is a counter to put into the Position.
        typed(string(R.string.position_details_fullmove_number_description), "")
        assertEquals(1, state().fullmoveNumber)

        typed(string(R.string.position_details_fullmove_number_description), "0")
        assertEquals(1, state().fullmoveNumber)
    }

    @Test
    fun aCounterTypedWithALeadingZeroIsDeclaredAndShownAsItsNumber() {
        show()

        // 01 is the fullmove number the owner already holds, written differently: the field shows the
        // number the Position holds, because that number is what exports.
        typed(string(R.string.position_details_fullmove_number_description), "01")

        assertEquals(1, state().fullmoveNumber)
        compose.onNodeWithText("01").assertDoesNotExist()
        compose.onNodeWithText("1").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anIllegalPositionIsAdvisedAboutAndDoneStaysUsable() {
        var done = 0
        // Two white kings: no real game could reach this, and it is still the owner's to export.
        show(start = Fen.parse("4k3/8/8/8/8/8/8/4KK2 w - - 0 1"), onDone = { done++ })

        compose.onNodeWithText(
            string(R.string.position_details_illegal_advisory, "White has 2 kings"),
        ).performScrollTo().assertIsDisplayed()
        described(string(R.string.position_details_done_description)).performScrollTo().assertIsEnabled()
            .performClick()

        assertEquals(1, done)
        assertEquals(Fen.parse("4k3/8/8/8/8/8/8/4KK2 w - - 0 1"), state())
    }

    @Test
    fun aLegalPositionGetsNoAdvisory() {
        show()

        compose.onNodeWithText("⚠", substring = true).assertDoesNotExist()
    }

    @Test
    fun doneAndTheWayBackBothReturnToTheBoard() {
        var done = 0
        show(onDone = { done++ })

        described(string(R.string.position_details_done_description)).performScrollTo().performClick()
        described(string(R.string.position_details_back_description)).performClick()

        assertEquals(2, done)
    }

    @Test
    fun everyControlIsLabelledForAScreenReader() {
        show()

        val descriptions = listOf(
            string(R.string.position_details_back_description),
            string(R.string.position_details_done_description),
            sideToMove(string(R.string.position_details_white_label)),
            sideToMove(string(R.string.position_details_black_label)),
            castling(R.string.position_details_white_king_side_label),
            castling(R.string.position_details_white_queen_side_label),
            castling(R.string.position_details_black_king_side_label),
            castling(R.string.position_details_black_queen_side_label),
            string(R.string.position_details_en_passant_none_description),
            enPassantTarget(string(R.string.position_details_en_passant_none_label)),
            string(R.string.position_details_halfmove_clock_description),
            string(R.string.position_details_fullmove_number_description),
        )

        for (description in descriptions) {
            described(description).assertExists()
        }

        // The section headings are read out as the form's structure, not as controls.
        compose.onNodeWithText(string(R.string.position_details_side_to_move_title)).assertExists()
        compose.onNodeWithText(string(R.string.position_details_castling_title)).assertExists()
        compose.onNodeWithText(string(R.string.position_details_en_passant_title)).assertExists()
        compose.onNodeWithText(string(R.string.position_details_halfmove_clock_label)).assertExists()
        compose.onNodeWithText(string(R.string.position_details_fullmove_number_label)).assertExists()
    }
}
