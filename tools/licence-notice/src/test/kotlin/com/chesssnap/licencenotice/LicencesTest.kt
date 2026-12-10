package com.chesssnap.licencenotice

import kotlin.test.Test
import kotlin.test.assertEquals

class LicencesTest {

    @Test
    fun `the names metadata publishes are written as licence identifiers`() {
        val cases = listOf(
            "The Apache Software License, Version 2.0" to "Apache-2.0",
            "Apache License, Version 2.0" to "Apache-2.0",
            "Apache-2.0" to "Apache-2.0",
            "The MIT License" to "MIT",
            "MIT License" to "MIT",
            "BSD 3-Clause \"New\" or \"Revised\" License" to "BSD-3-Clause",
            "The BSD 2-Clause License" to "BSD-2-Clause",
            "CC0 1.0 Universal" to "CC0-1.0",
            "Eclipse Public License - v 2.0" to "EPL-2.0",
            "Mozilla Public License Version 2.0" to "MPL-2.0",
            "The Unlicense" to "Unlicense",
        )

        for ((raw, expected) in cases) {
            assertEquals(expected, Licences.normalise(raw), raw)
        }
    }

    @Test
    fun `a licence name that states an older version is not written as the current one`() {
        assertEquals("Apache-1.1", Licences.normalise("Apache License, Version 1.1"))
        assertEquals("EPL-1.0", Licences.normalise("Eclipse Public License - v 1.0"))
        assertEquals("MPL-1.1", Licences.normalise("Mozilla Public License Version 1.1"))
        assertEquals("Apache-2.0", Licences.normalise("Apache License, Version 2.0"))
    }

    @Test
    fun `a licence the table does not know is kept as published rather than guessed`() {
        assertEquals("ChessSnap Commercial Terms", Licences.normalise("  ChessSnap Commercial Terms  "))
    }

    @Test
    fun `a component's licences are de-duplicated and joined the way SPDX joins them`() {
        assertEquals(
            "Apache-2.0 AND BSD-3-Clause",
            Licences.joined(listOf("The Apache Software License, Version 2.0", "BSD-3-Clause", "Apache-2.0")),
        )
    }

    @Test
    fun `a source that metadata does not state is the place the artefact is published`() {
        val androidx = ShippedComponent("androidx.compose.ui:ui", "1.13.0", listOf("Apache-2.0"), "")
        val central = ShippedComponent("org.jspecify:jspecify", "1.0.0", listOf("Apache-2.0"), "")
        val inTree = ShippedComponent(":chess-core", "in-tree", listOf("Apache-2.0"), "")

        assertEquals("https://maven.google.com/web/index.html#androidx.compose.ui:ui:1.13.0", Licences.sourceOf(androidx))
        assertEquals("https://repo1.maven.org/maven2/org/jspecify/jspecify/1.0.0/", Licences.sourceOf(central))
        assertEquals("this repository", Licences.sourceOf(inTree))
    }

    @Test
    fun `a source metadata does state is used as it is`() {
        val component = ShippedComponent("org.jspecify:jspecify", "1.0.0", listOf("Apache-2.0"), " http://jspecify.org/ ")

        assertEquals("http://jspecify.org/", Licences.sourceOf(component))
    }
}
