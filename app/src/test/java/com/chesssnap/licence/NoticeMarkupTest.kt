package com.chesssnap.licence

import kotlin.test.Test
import kotlin.test.assertEquals

class NoticeMarkupTest {

    @Test
    fun `text the document does not mark up is one run of itself`() {
        assertEquals(listOf(NoticeRun("plain words")), NoticeMarkup.runs("plain words"))
    }

    @Test
    fun `empty text is no runs at all`() {
        assertEquals(emptyList(), NoticeMarkup.runs(""))
    }

    @Test
    fun `a code span keeps its words and loses its backticks`() {
        assertEquals(
            listOf(
                NoticeRun("regenerate with "),
                NoticeRun("./gradlew licenceNotice", NoticeRunKind.Code),
                NoticeRun(" today"),
            ),
            NoticeMarkup.runs("regenerate with `./gradlew licenceNotice` today"),
        )
    }

    @Test
    fun `bold and emphasis keep their words and lose their asterisks`() {
        assertEquals(
            listOf(
                NoticeRun("the "),
                NoticeRun("licence of the data", NoticeRunKind.Emphasis),
                NoticeRun(" and "),
                NoticeRun("Source", NoticeRunKind.Emphasis),
            ),
            NoticeMarkup.runs("the **licence of the data** and *Source*"),
        )
    }

    @Test
    fun `a link becomes its label, because a phone cannot open a repository path`() {
        assertEquals(
            listOf(
                NoticeRun("see "),
                NoticeRun("ADR-0001"),
                NoticeRun(" for why"),
            ),
            NoticeMarkup.runs("see [ADR-0001](../../app/docs/adr/0001-permissive-licences-only.md) for why"),
        )
    }

    @Test
    fun `a link label keeps the code span inside it`() {
        assertEquals(
            listOf(
                NoticeRun("measured in "),
                NoticeRun("tools/recogniser-spike/README.md", NoticeRunKind.Code),
            ),
            NoticeMarkup.runs("measured in [`tools/recogniser-spike/README.md`](../../tools/recogniser-spike/README.md)"),
        )
    }

    @Test
    fun `markup that never closes is left as the text it is`() {
        assertEquals(listOf(NoticeRun("an `unclosed span")), NoticeMarkup.runs("an `unclosed span"))
        assertEquals(listOf(NoticeRun("a [label without a target")), NoticeMarkup.runs("a [label without a target"))
    }
}
