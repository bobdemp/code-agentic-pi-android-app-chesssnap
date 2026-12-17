package com.chesssnap.recognition

import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The owner's fixture set's own promise: every board in it is traceable.
 *
 * The set is only worth measuring against if a reader can say, for each board, who supplied it, what it
 * shows, what permission it was supplied under, which Position it holds and who approved that Position.
 * That record lives in `tools/owner-fixtures/manifest.json`, and these tests hold it to it: the files are
 * the bytes pinned, the expected FENs are parseable and labelled, measurement-only is recorded as
 * measurement and is never training data, and the owner's piece set is recorded alongside them (#42).
 */
class OwnerFixturesTest {

    @Test
    fun `every fixture records who supplied it, what it shows, what permission it was supplied under and its FEN`() {
        assertTrue(OwnerFixtures.all.isNotEmpty(), "the owner's set is what the bar is measured on")

        for (fixture in OwnerFixtures.all) {
            assertTrue(fixture.id.isNotBlank(), "a fixture needs a name")
            assertTrue(fixture.file.isFile, "${fixture.id}: ${fixture.file} is not a file")
            assertEquals(
                fixture.sha256,
                sha256(fixture.file),
                "${fixture.id}: the file is not the bytes the set pinned",
            )
            assertTrue(fixture.shows.isNotBlank(), "${fixture.id}: the set does not say what the board shows")
            assertTrue(
                fixture.provenance.takenBy.isNotBlank(),
                "${fixture.id}: the set does not say who supplied the board",
            )
            assertTrue(
                fixture.provenance.suppliedVia.isNotBlank(),
                "${fixture.id}: the set does not say how the board reached the repository",
            )
            assertTrue(
                fixture.provenance.permission.isNotBlank(),
                "${fixture.id}: the set does not say what permission the board was supplied under",
            )
            assertTrue(
                fixture.provenance.trainingNote.isNotBlank(),
                "${fixture.id}: the set does not record what the board may be used for",
            )
            assertTrue(
                fixture.expected.pieces.isNotEmpty(),
                "${fixture.id}: the expected FEN states no square at all",
            )
        }
    }

    @Test
    fun `every expected FEN records who labelled it and whether the owner has approved it`() {
        for (fixture in OwnerFixtures.all) {
            assertTrue(fixture.label.labelledBy.isNotBlank(), "${fixture.id}: nobody is recorded as labelling the FEN")
            assertTrue(
                fixture.label.labelledOn.isNotBlank(),
                "${fixture.id}: the labelling is not dated",
            )
            assertTrue(fixture.label.note.isNotBlank(), "${fixture.id}: the label does not say how it was checked")
        }
    }

    @Test
    fun `the owner's piece set is recorded with the set and its files are the ones the app draws`() {
        val pieceSet = OwnerFixtures.pieceSet

        assertTrue(pieceSet.name.isNotBlank(), "the set records no name for the owner's piece set")
        assertTrue(pieceSet.suppliedBy.isNotBlank(), "the set records no one as supplying the piece set")
        assertTrue(pieceSet.suppliedVia.isNotBlank(), "the set does not say where the piece set came from")

        // The twelve pieces and the two square tiles are the owner's set, each pinned by its bytes.
        assertEquals(14, pieceSet.files.size, "the set's piece set is twelve pieces and two square tiles")
        for ((name, sha256) in pieceSet.files) {
            val file = File(pieceSet.recordedIn, name)
            assertTrue(file.isFile, "the recorded piece set names $name, which is not at $file")
            assertEquals(sha256, sha256(file), "$name is not the bytes the set recorded")
        }
    }

    @Test
    fun `a measurement-only board is recorded as measurement and is never training data`() {
        for (fixture in OwnerFixtures.trainable) {
            val training = fixture.provenance.training
            assertTrue(
                training is TrainingPermission.Permitted,
                "${fixture.id} is training data without written permission",
            )
            assertTrue(training.writtenPermission.isNotBlank(), "${fixture.id} states no written permission")
        }

        val photo = OwnerFixtures.byId("owner-board-01")
        assertTrue(photo.provenance.training is TrainingPermission.MeasurementOnly)
        assertTrue(
            photo.provenance.trainingNote.contains("measurement", ignoreCase = true),
            "measurement-only is recorded as measurement",
        )
        assertFalse(photo in OwnerFixtures.trainable, "a measurement-only board is never training data")
    }

    @Test
    fun `the owner's own photograph is measured only, with no training permission on file`() {
        val photo = OwnerFixtures.byId("owner-board-01")

        assertEquals(FixtureKind.PHOTOGRAPH, photo.kind)
        assertTrue(photo.provenance.training is TrainingPermission.MeasurementOnly)
        assertTrue(photo.provenance.trainingNote.contains("written permission"), "the gap is stated, not assumed")
    }

    @Test
    fun `a fixture that records an outline records one inside the picture`() {
        for (fixture in OwnerFixtures.all) {
            val outline = fixture.outline ?: continue
            val corners = listOf(outline.topLeft, outline.topRight, outline.bottomRight, outline.bottomLeft)
            for (point in corners) {
                assertTrue(
                    point.x in 0f..1f && point.y in 0f..1f,
                    "${fixture.id}: the recorded outline has $point outside the picture",
                )
            }
            assertEquals(4, corners.toSet().size, "${fixture.id}: the recorded outline is not four corners")
        }
    }

    @Test
    fun `a lichess screenshot is scored as a Digital board beside the photographs`() {
        assertEquals(BoardKind.PHOTOGRAPH, FixtureKind.PHOTOGRAPH.reportKind)
        assertEquals(
            BoardKind.DIGITAL,
            FixtureKind.SCREENSHOT.reportKind,
            "a screenshot is read by the Digital board's rules and scored by the same columns",
        )
    }

    @Test
    fun `the set records what it still awaits from the owner`() {
        val awaited = OwnerFixtures.stillAwaited.joinToString(" ")

        // The owner has confirmed, in words, that the boards are the wooden set those photographs
        // show: that is no longer owed. The approval of the FENs and the lichess screenshots are.
        assertFalse(
            awaited.contains("confirmation of the piece set", ignoreCase = true),
            "the set still awaits a confirmation of the piece set the owner has given: $awaited",
        )
        assertTrue(awaited.contains("lichess", ignoreCase = true), "the set no longer says it awaits lichess screenshots")
        assertTrue(awaited.contains("approval", ignoreCase = true), "the set no longer says it awaits the owner's approval")
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
}
