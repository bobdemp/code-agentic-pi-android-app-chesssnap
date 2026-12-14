package com.chesssnap.ui

import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chesssnap.R
import com.chesssnap.core.CastlingRight
import com.chesssnap.core.Color
import com.chesssnap.core.Fen
import com.chesssnap.core.Position
import com.chesssnap.core.Square
import com.chesssnap.export.ExportActions
import com.chesssnap.ui.theme.ChessSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Export, as it leaves the phone: both notations shown in full, and exactly what is shown going to the
 * clipboard or into the share sheet's intent.
 *
 * The two things that leave are asserted at their own boundary — the real clipboard for Copy, the real
 * intent for Share — so a payload the screen shortened, reformatted or re-encoded on the way out fails
 * here even though the FEN codec is right. Nothing in these tests can see a file: the phone's file
 * directories are compared before and after, which is what "Export writes no files" means.
 */
@RunWith(AndroidJUnit4::class)
class ExportScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Every Intent the screen starts, so the share sheet's payload can be asserted without a chooser. */
    private val launched = mutableListOf<Intent>()

    // A position with every declared field set, so the payload shows more than the empty FEN values.
    private val position = Position.initial().copy(
        sideToMove = Color.BLACK,
        castlingRights = setOf(CastlingRight.WHITE_KING_SIDE),
        enPassantTarget = Square.of("e6"),
        halfmoveClock = 3,
        fullmoveNumber = 21,
    )
    private val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b K e6 3 21"
    private val pgn = """
        [SetUp "1"]
        [FEN "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b K e6 3 21"]

        *
    """.trimIndent()

    private fun string(id: Int): String = context.getString(id)

    private fun string(id: Int, vararg args: String): String = context.getString(id, *args)

    private fun show(
        position: Position = this.position,
        onBack: () -> Unit = {},
        onShowLicenceNotice: () -> Unit = {},
    ) {
        compose.setContent {
            ChessSnapTheme {
                ExportScreen(
                    position = position,
                    onBack = onBack,
                    onShowLicenceNotice = onShowLicenceNotice,
                    actions = ExportActions(context) { intent -> launched += intent },
                )
            }
        }
    }

    private fun click(description: String) = compose.onNodeWithContentDescription(description).performClick()

    /** A control below the payloads: scrolled to, because the screen scrolls rather than truncating. */
    private fun clickInList(description: String) =
        compose.onNodeWithContentDescription(description).performScrollTo().performClick()

    private fun clipboardText(): String? =
        context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()

    /** The Intent the system share sheet would carry, taken apart from the chooser around it. */
    private fun sharedIntent(): Intent = launched.single().let { chooser ->
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val shared = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, shared.action)
        assertEquals("text/plain", shared.type)
        shared
    }

    private fun filesOnDisk(): List<String> = listOf(context.filesDir, context.cacheDir)
        .flatMap { directory -> directory.walkTopDown().drop(1).map { it.path to it.length() } }
        .sortedBy { (path, _) -> path }
        .map { (path, size) -> "$path:$size" }

    @Test
    fun bothNotationsAreShownInFullAndScrolledRatherThanTruncated() {
        show()

        compose.onNodeWithText(string(R.string.export_fen_title)).assertIsDisplayed()
        compose.onNodeWithText(fen).assertIsDisplayed()
        // The PGN is taller than the screen once the FEN has been shown: it is scrolled to, and what is
        // there is the whole payload — SetUp, the FEN tag and the result, with no ellipsis.
        compose.onNodeWithText(string(R.string.export_pgn_title)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(pgn).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun copyingTheFenPutsExactlyTheShownFenOnTheClipboard() {
        show()

        compose.onNodeWithText(fen).assertIsDisplayed()
        clickInList(string(R.string.export_copy_description, "FEN"))

        assertEquals(fen, clipboardText())
    }

    @Test
    fun copyingThePgnPutsExactlyTheShownPgnOnTheClipboard() {
        show()

        compose.onNodeWithText(pgn).performScrollTo().assertIsDisplayed()
        clickInList(string(R.string.export_copy_description, "PGN"))

        assertEquals(pgn, clipboardText())
    }

    @Test
    fun sharingTheFenSendsExactlyTheShownFenThroughTheShareSheet() {
        show()

        compose.onNodeWithText(fen).assertIsDisplayed()
        clickInList(string(R.string.export_share_description, "FEN"))

        assertEquals(fen, sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun sharingThePgnSendsExactlyTheShownPgnThroughTheShareSheet() {
        show()

        compose.onNodeWithText(pgn).performScrollTo().assertIsDisplayed()
        clickInList(string(R.string.export_share_description, "PGN"))

        assertEquals(pgn, sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun anIllegalPositionKeepsBothNotationsAndBothWaysOut() {
        // Two white kings: an Illegal Position, and still the owner's to export (ADR-0002).
        val illegal = Fen.parse("4k3/8/8/8/8/8/8/4KK2 w - - 0 1")
        show(position = illegal)
        val illegalFen = "4k3/8/8/8/8/8/8/4KK2 w - - 0 1"

        compose.onNodeWithText(illegalFen).assertIsDisplayed()
        clickInList(string(R.string.export_copy_description, "FEN"))
        assertEquals(illegalFen, clipboardText())

        clickInList(string(R.string.export_share_description, "PGN"))
        assertEquals(
            """
            [SetUp "1"]
            [FEN "4k3/8/8/8/8/8/8/4KK2 w - - 0 1"]

            *
            """.trimIndent(),
            sharedIntent().getStringExtra(Intent.EXTRA_TEXT),
        )
    }

    @Test
    fun theLicenceNoticeIsReachableFromHere() {
        var licences = 0
        show(onShowLicenceNotice = { licences++ })

        clickInList(string(R.string.licence_notice_action_description))

        assertEquals(1, licences)
    }

    @Test
    fun exportWritesNoFile() {
        show()
        val before = filesOnDisk()

        clickInList(string(R.string.export_copy_description, "FEN"))
        clickInList(string(R.string.export_copy_description, "PGN"))
        clickInList(string(R.string.export_share_description, "FEN"))
        clickInList(string(R.string.export_share_description, "PGN"))

        assertEquals(before, filesOnDisk())
    }

    @Test
    fun backReturnsToTheBoardFromAnArrow() {
        var back = 0
        show(onBack = { back++ })

        click(string(R.string.export_back_description))

        assertEquals(1, back)
        // The way back is an arrow, not the word: every back control in the app looks the same.
        compose.onNodeWithText("Back").assertDoesNotExist()
    }
}
