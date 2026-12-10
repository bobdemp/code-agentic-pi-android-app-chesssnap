package com.chesssnap.licencenotice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ComponentsTest {

    @Test
    fun `a row is coordinate, version, licence names and source`() {
        val components = Components.parse(
            "androidx.compose.ui:ui-android\t1.13.0\tThe Apache Software License, Version 2.0\thttps://developer.android.com/\n",
        )

        assertEquals(
            listOf(
                ShippedComponent(
                    coordinate = "androidx.compose.ui:ui-android",
                    version = "1.13.0",
                    licences = listOf("The Apache Software License, Version 2.0"),
                    source = "https://developer.android.com/",
                ),
            ),
            components,
        )
    }

    @Test
    fun `blank lines and comments are not components`() {
        val components = Components.parse(
            """
            # written by :app:licenceComponents

            org.jetbrains.kotlin:kotlin-stdlib	2.4.20	Apache-2.0	https://kotlinlang.org/

            """.trimIndent(),
        )

        assertEquals(listOf("org.jetbrains.kotlin:kotlin-stdlib"), components.map { it.coordinate })
    }

    @Test
    fun `an empty licence column parses as no licence rather than as a licence named empty`() {
        val components = Components.parse("com.example:thing\t1.0\t\thttps://example.com/\n")

        assertEquals(emptyList(), components.single().licences)
    }

    @Test
    fun `a row without a version says which line is wrong`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            Components.parse("fine:component\t1.0\tMIT\thttps://example.com/\nbroken\n")
        }

        assertEquals("resolved dependency graph line 2: expected 'coordinate, version, licence, source': broken", failure.message)
    }

    @Test
    fun `each licence name in a column is kept, so one component may carry several`() {
        val components = Components.parse("androidx.camera:camera-core\t1.7.0\tApache-2.0; BSD-3-Clause\thttps://example.com/\n")

        assertEquals(listOf("Apache-2.0", "BSD-3-Clause"), components.single().licences)
    }
}
