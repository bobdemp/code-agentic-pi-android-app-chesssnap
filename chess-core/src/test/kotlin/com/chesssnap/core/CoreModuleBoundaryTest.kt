package com.chesssnap.core

import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * `:chess-core` is plain Kotlin/JVM (ADR-0004): the pure chess logic must test in milliseconds
 * on a JVM, never through an emulator and never against an Android type.
 *
 * These lookups are the cheapest way to hold that boundary: while the module is Android-free they
 * cannot resolve. The day an Android or AndroidX artifact is added to this module's dependencies,
 * the platform classes become visible, these tests fail, and the mistake is caught in the fast lane
 * instead of at runtime.
 */
class CoreModuleBoundaryTest {

    @Test
    fun `android platform types are not visible to the core module`() {
        val androidTypes = listOf(
            "android.os.Build",
            "android.util.Log",
            "android.net.Uri",
        )

        for (androidType in androidTypes) {
            assertFailsWith<ClassNotFoundException>("$androidType must not be on the :chess-core classpath") {
                Class.forName(androidType)
            }
        }
    }
}
