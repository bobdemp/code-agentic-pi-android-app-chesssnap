package com.chesssnap.licencenotice

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertNull

class NoticeCheckTest {

    private val committed = """
        # Third-party notices

        | Component | Version | Licence | Source |
        | --- | --- | --- | --- |
        | com.example:a | 1.0 | MIT | https://example.com/ |
    """.trimIndent() + "\n"

    @Test
    fun `a notice that matches the graph has nothing to say`() {
        assertNull(NoticeCheck.difference(committed, committed))
    }

    @Test
    fun `line endings are a checkout artefact, not a stale notice`() {
        assertNull(NoticeCheck.difference(committed.replace("\n", "\r\n"), committed))
    }

    @Test
    fun `a notice that no longer matches points at the first line that differs`() {
        val generated = committed.replace("com.example:a", "com.example:b")

        val difference = NoticeCheck.difference(committed, generated)

        assertContains(difference!!, "line 5")
        assertContains(difference, "committed: | com.example:a | 1.0 | MIT | https://example.com/ |")
        assertContains(difference, "resolved:  | com.example:b | 1.0 | MIT | https://example.com/ |")
    }

    @Test
    fun `a component added to the graph is a notice that is too short`() {
        val generated = committed + "| com.example:b | 1.0 | MIT | https://example.com/ |\n"

        assertContains(NoticeCheck.difference(committed, generated)!!, "line 6")
    }
}
