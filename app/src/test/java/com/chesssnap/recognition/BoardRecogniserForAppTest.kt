package com.chesssnap.recognition

import java.io.File
import kotlin.test.Test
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

    private val pinned: Set<String> = File(
        requireNotNull(System.getProperty("spike.dir")) { "spike.dir is set by :app's build" },
    ).resolve("model-pins.tsv").readLines()
        .map(String::trim)
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { it.substringBefore('\t') }
        .toSet()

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
}
