package com.chesssnap.licence

/**
 * The Licence notice, as the app shows it: the committed document parsed into the blocks a screen can
 * render.
 *
 * The document is the record — committed at `app/docs/THIRD-PARTY-NOTICES.md` and generated from the
 * resolved dependency graph — so the app shows the words that are committed rather than a second
 * copy that could disagree. The parser understands the small subset of Markdown the document is
 * written in: headings, paragraphs, list items and tables. It is deliberately not a Markdown
 * implementation; anything else would let the app and the repository drift apart in formatting.
 */
data class LicenceNotice(val title: String, val blocks: List<Block>) {

    sealed interface Block {

        data class Heading(val level: Int, val text: String) : Block

        /** One paragraph; hard-wrapped source lines are joined, as Markdown would join them. */
        data class Paragraph(val text: String) : Block

        data class ListItems(val items: List<Item>) : Block

        data class Table(val header: List<String>, val rows: List<List<String>>) : Block

        /** One list item and the marker the document gave it: `•` for a bullet, `1.` for a step. */
        data class Item(val marker: String, val text: String)
    }

    companion object {

        private val heading = Regex("^(#{1,6}) +(.*)$")
        private val bullet = Regex("^[-*+] +(.*)$")
        private val numbered = Regex("^(\\d+[.)]) +(.*)$")
        private val separatorCell = Regex("^:?-{3,}:?$")

        fun parse(markdown: String): LicenceNotice {
            var title: String? = null
            val blocks = mutableListOf<Block>()

            var paragraph = mutableListOf<String>()
            var items = mutableListOf<Block.Item>()
            var table = mutableListOf<List<String>>()

            fun flushParagraph() {
                if (paragraph.isNotEmpty()) {
                    blocks += Block.Paragraph(paragraph.joinToString(" "))
                    paragraph = mutableListOf()
                }
            }

            fun flushItems() {
                if (items.isNotEmpty()) {
                    blocks += Block.ListItems(items)
                    items = mutableListOf()
                }
            }

            fun flushTable() {
                if (table.isNotEmpty()) {
                    blocks += Block.Table(header = table.first(), rows = table.drop(1))
                    table = mutableListOf()
                }
            }

            fun flushAll() {
                flushParagraph()
                flushItems()
                flushTable()
            }

            for (raw in markdown.replace("\r\n", "\n").split('\n')) {
                val line = raw.trim()
                val headingMatch = heading.matchEntire(line)
                val bulletMatch = bullet.matchEntire(line)
                val numberedMatch = numbered.matchEntire(line)

                when {
                    line.isEmpty() -> flushAll()

                    headingMatch != null -> {
                        flushAll()
                        val (hashes, text) = headingMatch.destructured
                        if (hashes.length == 1 && title == null) {
                            title = text.trim()
                        } else {
                            blocks += Block.Heading(hashes.length, text.trim())
                        }
                    }

                    line.startsWith("|") -> {
                        flushParagraph()
                        flushItems()
                        val cells = line.trim('|').split('|').map { it.trim() }
                        if (!cells.all(separatorCell::matches)) table += cells
                    }

                    bulletMatch != null -> {
                        flushParagraph()
                        flushTable()
                        items += Block.Item("•", bulletMatch.groupValues[1])
                    }

                    numberedMatch != null -> {
                        flushParagraph()
                        flushTable()
                        val (marker, text) = numberedMatch.destructured
                        items += Block.Item(marker, text)
                    }

                    // A hard-wrapped list item continues that item, as Markdown joins it; only a
                    // line after a paragraph continues a paragraph.
                    items.isNotEmpty() -> items[items.lastIndex] =
                        items.last().copy(text = items.last().text + " " + line)

                    else -> {
                        flushTable()
                        paragraph += line
                    }
                }
            }
            flushAll()

            return LicenceNotice(
                title = requireNotNull(title) {
                    "the Licence notice has no title: expected a '# ' heading naming the document"
                },
                blocks = blocks,
            )
        }
    }
}
