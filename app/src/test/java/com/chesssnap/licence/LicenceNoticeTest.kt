package com.chesssnap.licence

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The Licence notice, as the app reads it: the committed document
 * (`app/docs/THIRD-PARTY-NOTICES.md`, copied into assets at build time) parsed into the blocks a
 * screen can show. The committed document itself is the subject, so a notice that stops being a
 * notice fails here rather than on a phone.
 */
class LicenceNoticeTest {

    private val committed = File(
        requireNotNull(System.getProperty("licence.notice.dir")) { "licence.notice.dir is set by :app's build" },
        "THIRD-PARTY-NOTICES.md",
    ).readText()

    private fun parse(markdown: String) = LicenceNotice.parse(markdown)

    @Test
    fun `the committed notice carries the title, both sections and a licence for every component`() {
        val notice = parse(committed)

        assertEquals("Third-party notices", notice.title)
        val headings = notice.blocks.filterIsInstance<LicenceNotice.Block.Heading>().map { it.text }
        assertTrue("Libraries shipped in the app" in headings, "headings were $headings")
        assertTrue("Model weights and training data" in headings, "headings were $headings")

        val table = notice.blocks.filterIsInstance<LicenceNotice.Block.Table>().first()
        assertEquals(listOf("Component", "Licence", "Source"), table.header)
        assertTrue(table.rows.size >= 50, "only ${table.rows.size} components listed")
        assertTrue(table.rows.all { it.size == 3 })
        assertTrue(table.rows.all { it[1].isNotBlank() }, "a component has no licence: $table.rows")
        assertTrue(table.rows.all { it[2].isNotBlank() }, "a component has no source: $table.rows")
        assertTrue(table.rows.any { it[0] == ":chess-core" && it[1] == "Apache-2.0" })
        assertTrue(table.rows.any { it[0].startsWith("androidx.camera:camera-core") })
    }

    @Test
    fun `the committed notice records what ships, its provenance and the ADR-0001 rationale`() {
        val notice = parse(committed)
        val text = notice.blocks.joinToString("\n") { block ->
            when (block) {
                is LicenceNotice.Block.Heading -> block.text
                is LicenceNotice.Block.Paragraph -> block.text
                is LicenceNotice.Block.ListItems -> block.items.joinToString(" ") { it.text }
                is LicenceNotice.Block.Table -> block.rows.joinToString(" ") { it.joinToString(" ") }
            }
        }

        // What ships: both models, committed, so the app's own reading of the notice says so.
        assertTrue("all are committed" in text, "the notice does not say the weights ship")
        assertTrue("detector-small_int8.onnx" in text, "the piece detector is not recorded")
        assertTrue(
            "5bffbc81d60e122c404867bb12964ff4eac2127d9fc21f36ad262fcc97c7f6df" in text,
            "the piece detector's pin is not recorded",
        )
        assertTrue(
            "rfdetr==1.13.2" in text && "roboflow/rf-detr" in text,
            "the detector's own licence, Apache-2.0 RF-DETR, is not recorded",
        )
        assertTrue(
            "https://creativecommons.org/licenses/by/4.0/" in text,
            "the CC BY 4.0 attribution the detector's training data requires is not recorded",
        )
        // Every dataset behind the detector, named: the one MIT set and the one CC BY 4.0 set.
        assertTrue("acapitani" in text, "the detector's MIT training set is not credited")
        assertTrue("chess-pieces-mjzgj" in text, "the detector's CC BY 4.0 training set is not credited")
        // The two classifiers the detector replaces no longer ship, so no file of theirs is recorded.
        assertTrue(
            "zochess-piece-classifier.onnx" !in text && "occupancy-classifier-int8.onnx" !in text,
            "the notice still records a classifier weight file the app no longer ships",
        )
        assertTrue("corner-model.onnx" in text, "the trained corner model is not recorded")
        assertTrue(
            "1c8074d1fca822dcdd728a930a673f78733109cfacffe838df0779f3dfe5da09" in text,
            "the corner model's pin is not recorded",
        )
        assertTrue(
            "perspective warps" in text.lowercase(),
            "the corner model's training data is not recorded as warps of the fixture photographs",
        )
        assertTrue(
            "Wilfredo Rodr" in text && "CC0 1.0" in text,
            "the CC0 photographs the corner model was trained on are not credited",
        )
        assertTrue(
            "tools/corner-model/train.py" in text,
            "the corner model's training tool is not recorded",
        )
        assertTrue(
            "no third-party chess artwork" in text,
            "the corner model's data is not distinguished from third-party chess artwork",
        )
        assertTrue("ADR-0001" in text, "the notice does not carry the ADR-0001 rationale")
        assertTrue("CC BY 4.0" in text, "the training-data licence is not recorded")
        assertTrue("AGPL-3.0" in text, "what was ruled out is not recorded")
        assertTrue("ChessReD" in text, "the non-commercial data that was ruled out is not recorded")
    }

    @Test
    fun `a level-one heading is the title and later levels are headings in the body`() {
        val notice = parse(
            """
            # Licence notices

            ## Shipped

            ### Models
            """.trimIndent(),
        )

        assertEquals("Licence notices", notice.title)
        assertEquals(
            listOf(
                LicenceNotice.Block.Heading(2, "Shipped"),
                LicenceNotice.Block.Heading(3, "Models"),
            ),
            notice.blocks,
        )
    }

    @Test
    fun `wrapped source lines are one paragraph, not one per line`() {
        val notice = parse(
            """
            # Notice

            Regenerate this file with `./gradlew licenceNotice`, and CI
            fails when it no longer matches.
            """.trimIndent(),
        )

        assertEquals(
            listOf(LicenceNotice.Block.Paragraph("Regenerate this file with `./gradlew licenceNotice`, and CI fails when it no longer matches.")),
            notice.blocks,
        )
    }

    @Test
    fun `a table row is a row, and the row that only separates header from body is not`() {
        val notice = parse(
            """
            # Notice

            | Component | Licence |
            | --- | --- |
            | com.example:a | MIT |
            | com.example:b | Apache-2.0 |
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                LicenceNotice.Block.Table(
                    header = listOf("Component", "Licence"),
                    rows = listOf(
                        listOf("com.example:a", "MIT"),
                        listOf("com.example:b", "Apache-2.0"),
                    ),
                ),
            ),
            notice.blocks,
        )
    }

    @Test
    fun `bulleted and numbered items keep the marker the document gave them`() {
        val notice = parse(
            """
            # Notice

            - first
            - second

            1. one
            2. two
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                LicenceNotice.Block.ListItems(
                    listOf(LicenceNotice.Block.Item("•", "first"), LicenceNotice.Block.Item("•", "second")),
                ),
                LicenceNotice.Block.ListItems(
                    listOf(LicenceNotice.Block.Item("1.", "one"), LicenceNotice.Block.Item("2.", "two")),
                ),
            ),
            notice.blocks,
        )
    }

    @Test
    fun `a list item wrapped over two lines is still one item`() {
        val notice = parse(
            """
            # Notice

            - first item, written
              over two lines
            - second item
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                LicenceNotice.Block.ListItems(
                    listOf(
                        LicenceNotice.Block.Item("•", "first item, written over two lines"),
                        LicenceNotice.Block.Item("•", "second item"),
                    ),
                ),
            ),
            notice.blocks,
        )
    }

    @Test
    fun `line endings a checkout rewrote do not change what the notice says`() {
        assertEquals(parse(committed), parse(committed.replace("\n", "\r\n")))
    }

    @Test
    fun `a document with no title is not a notice, and says so`() {
        val failure = assertFailsWith<IllegalArgumentException> { parse("Libraries\n\n| Component |\n") }

        assertTrue(failure.message!!.contains("title"), failure.message)
    }
}
