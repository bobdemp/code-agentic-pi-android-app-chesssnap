package com.chesssnap.licencenotice

import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The command the build and CI run, driven end to end: a resolved graph and a model section go in,
 * a notice comes out, and the same command then tells whether the committed notice still matches.
 */
class MainTest {

    private val output = ByteArrayOutputStream()
    private val errors = ByteArrayOutputStream()

    private fun run(vararg args: String): Int =
        runNotice(args.toList(), PrintStream(output), PrintStream(errors))

    private fun componentsOf(dir: Path): Path = dir.resolve("components.tsv")
    private fun modelsOf(dir: Path): Path = dir.resolve("model-notices.md")
    private fun overridesOf(dir: Path): Path = dir.resolve("licence-overrides.tsv")
    private fun docOf(dir: Path): Path = dir.resolve("THIRD-PARTY-NOTICES.md")

    private fun generate(dir: Path): Int = run(
        "--components", componentsOf(dir).toString(),
        "--models", modelsOf(dir).toString(),
        "--overrides", overridesOf(dir).toString(),
        "--doc", docOf(dir).toString(),
    )

    private fun check(dir: Path): Int = run(
        "--components", componentsOf(dir).toString(),
        "--models", modelsOf(dir).toString(),
        "--overrides", overridesOf(dir).toString(),
        "--doc", docOf(dir).toString(),
        "--check",
    )

    private fun writeInputs(dir: Path) {
        Files.writeString(
            componentsOf(dir),
            """
            # written by :app:licenceComponents
            androidx.camera:camera-core	1.7.0	Apache-2.0	https://developer.android.com/
            """.trimIndent() + "\n",
        )
        Files.writeString(modelsOf(dir), "## Model weights and training data\n\nNo weights ship yet.\n")
        Files.writeString(overridesOf(dir), "# coordinate\tlicence\tsource\n")
    }

    @Test
    fun `generating writes the notice and checking it then passes`(@TempDir dir: Path) {
        writeInputs(dir)

        assertEquals(0, generate(dir))
        assertContains(Files.readString(docOf(dir)), "| androidx.camera:camera-core | 1.7.0 | Apache-2.0 |")
        assertContains(Files.readString(docOf(dir)), "No weights ship yet.")

        assertEquals(0, check(dir), errors.toString())
    }

    @Test
    fun `a notice that has gone stale fails the check and says which command fixes it`(@TempDir dir: Path) {
        writeInputs(dir)
        generate(dir)
        Files.writeString(
            docOf(dir),
            Files.readString(docOf(dir)).replace("androidx.camera:camera-core", "androidx.camera:camera-view"),
        )

        assertEquals(1, check(dir))
        assertContains(errors.toString(), "THIRD-PARTY-NOTICES.md")
        assertContains(errors.toString(), "./gradlew licenceNotice")
    }

    @Test
    fun `a missing notice fails the check rather than being reported as up to date`(@TempDir dir: Path) {
        writeInputs(dir)

        assertEquals(1, check(dir))
        assertContains(errors.toString(), "THIRD-PARTY-NOTICES.md")
    }

    @Test
    fun `an unlicensed component fails generation and names the override file`(@TempDir dir: Path) {
        writeInputs(dir)
        Files.writeString(componentsOf(dir), "com.example:mystery\t0.1\t\t\n")

        assertEquals(1, generate(dir))
        assertContains(errors.toString(), "com.example:mystery")
        assertTrue(Files.notExists(docOf(dir)))
    }

    @Test
    fun `a malformed overrides file is a message, not a stack trace`(@TempDir dir: Path) {
        writeInputs(dir)
        Files.writeString(overridesOf(dir), "com.example:mystery\n")

        assertEquals(1, generate(dir))
        assertContains(errors.toString(), "licence overrides line 1")
    }

    @Test
    fun `an argument the command does not understand is a usage error, not a stale notice`(@TempDir dir: Path) {
        assertEquals(2, run("--components", componentsOf(dir).toString()))
        assertContains(errors.toString(), "--models")
    }
}
