package com.chesssnap.licencenotice

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NoticeDocumentTest {

    private val models = """
        ## Model weights and training data

        No weight file ships in this build yet.
    """.trimIndent()

    private val components = listOf(
        ShippedComponent("org.jetbrains.kotlin:kotlin-stdlib", "2.4.20", listOf("Apache-2.0"), "https://kotlinlang.org/"),
        ShippedComponent("androidx.camera:camera-core", "1.7.0", listOf("Apache-2.0", "BSD-3-Clause"), "https://developer.android.com/"),
    )

    private fun render(
        components: List<ShippedComponent> = this.components,
        models: String = this.models,
        overrides: Map<String, ComponentOverride> = emptyMap(),
    ) = NoticeDocument.render(components, models, overrides)

    @Test
    fun `the document says what it is, that it is generated, and how to regenerate it`() {
        val doc = render()

        assertTrue(doc.startsWith("# Third-party notices\n"))
        assertContains(doc, "./gradlew licenceNotice")
        assertContains(doc, "./gradlew checkLicenceNotice")
    }

    @Test
    fun `one table row per shipped component, sorted, with licence and source`() {
        val doc = render()

        val rows = doc.lines().filter { it.startsWith("| ") && !it.startsWith("| Component") && !it.startsWith("| ---") }
        assertEquals(
            listOf(
                "| androidx.camera:camera-core | Apache-2.0 AND BSD-3-Clause | https://developer.android.com/ |",
                "| org.jetbrains.kotlin:kotlin-stdlib | Apache-2.0 | https://kotlinlang.org/ |",
            ),
            rows,
        )
        assertContains(doc, "| Component | Licence | Source |")
    }

    @Test
    fun `a row names the package and its licence, never the version it resolved at`() {
        val doc = render()

        assertFalse(doc.contains("1.7.0"), "the table still states a version:\n$doc")
        assertFalse(doc.contains("2.4.20"), "the table still states a version:\n$doc")
    }

    @Test
    fun `the hand-maintained model section is carried through as written`() {
        assertContains(render(), models)
    }

    @Test
    fun `rendering twice gives the same bytes`() {
        assertEquals(render(), render())
        assertTrue(render().endsWith("\n"))
        assertEquals(1, render().takeLast(3).count { it == '\n' })
    }

    @Test
    fun `a component with no licence is a question for a human, not a row saying unknown`() {
        val unlicensed = listOf(ShippedComponent("com.example:mystery", "0.1", emptyList(), "https://example.com/"))

        val failure = assertFailsWith<IllegalArgumentException> { render(components = unlicensed) }

        assertContains(failure.message!!, "com.example:mystery")
        assertContains(failure.message!!, "licence-overrides.tsv")
    }

    @Test
    fun `an override records the licence a publish did not state`() {
        val unlicensed = listOf(ShippedComponent("com.example:mystery", "0.1", emptyList(), ""))

        val doc = render(
            components = unlicensed,
            overrides = mapOf("com.example:mystery" to ComponentOverride("MIT", "https://example.com/mystery")),
        )

        assertContains(doc, "| com.example:mystery | MIT | https://example.com/mystery |")
    }

    @Test
    fun `an override without a source keeps the source the graph resolved`() {
        val component = listOf(ShippedComponent("com.example:mystery", "0.1", emptyList(), "https://example.com/"))

        val doc = render(components = component, overrides = mapOf("com.example:mystery" to ComponentOverride("MIT", "")))

        assertContains(doc, "| com.example:mystery | MIT | https://example.com/ |")
    }

    @Test
    fun `an override a component has caught up with fails, because it would hide a relicence`() {
        val component = listOf(ShippedComponent("com.example:mystery", "0.1", listOf("Apache-2.0"), "https://example.com/"))

        val failure = assertFailsWith<IllegalArgumentException> {
            render(components = component, overrides = mapOf("com.example:mystery" to ComponentOverride("MIT", "")))
        }

        assertContains(failure.message!!, "com.example:mystery")
        assertContains(failure.message!!, "licence-overrides.tsv")
    }

    @Test
    fun `an override for a component the graph no longer resolves is stale and fails`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            render(overrides = mapOf("com.example:gone" to ComponentOverride("MIT", "")))
        }

        assertContains(failure.message!!, "com.example:gone")
    }

    @Test
    fun `a cell cannot break the table it is written into`() {
        val awkward = listOf(ShippedComponent("com.example:a", "1.0", listOf("MIT"), "https://example.com/a|b"))

        assertContains(render(components = awkward), "| com.example:a | MIT | https://example.com/a/b |")
    }
}
