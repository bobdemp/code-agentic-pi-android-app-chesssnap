package com.chesssnap.recognition

import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What makes a build "carry its weights": both pinned files listed, or none of them.
 *
 * The list of names the app checks is not this test's opinion — it is the pins the build ships and the
 * Licence notice records (`tools/recogniser-spike/model-pins.tsv`, resolved from the `spike.dir`
 * system property `:app` sets). A build listing all of them is armed; one listing even a single pin
 * fewer is not, because half a set answers every Scan with the scripted board while the build believes
 * it has the real recogniser (ADR-0010).
 */
class BoardRecogniserForAppTest {

    private val spikeDirectory: File = File(
        requireNotNull(System.getProperty("spike.dir")) { "spike.dir is set by :app's build" },
    )

    private val pins: Map<String, String> = spikeDirectory.resolve("model-pins.tsv").readLines()
        .map(String::trim)
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .associate { row -> row.substringBefore('\t') to row.split('\t')[1] }

    private val pinned: Set<String> = pins.keys

    @Test
    fun `a build that lists every pinned weight file carries its weights`() {
        assertTrue(carriesWeights(pinned), "the pins are $pinned")
    }

    @Test
    fun `a build that lists one pinned weight file fewer does not carry its weights`() {
        for (missing in pinned) {
            assertFalse(carriesWeights(pinned - missing), "a build without $missing was called armed")
        }
    }

    @Test
    fun `a build that lists no weight file at all does not carry its weights`() {
        assertFalse(carriesWeights(emptySet()))
    }

    @Test
    fun `the pins name the two weights the app ships, and each committed file is the one its pin names`() {
        // The app reads a photo with two models and no more: the corner model and the whole-board
        // detector. A pin for a file the app no longer reads is a weight it would still copy into the
        // APK, and a file whose bytes are not its pin is not the one that was measured.
        assertEquals(
            setOf(RecogniserWeights.CORNER_FILE, RecogniserWeights.DETECTOR_FILE),
            pinned,
            "the pins are $pinned",
        )
        for ((file, pin) in pins) {
            val weight = spikeDirectory.resolve("models").resolve(file)
            assertTrue(weight.isFile, "$file is pinned and not in ${weight.parentFile}")
            assertEquals(pin, sha256(weight), "$file is not the bytes its pin in model-pins.tsv records")
        }
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
}
