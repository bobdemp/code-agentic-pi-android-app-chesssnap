package com.chesssnap.licence

/** A stretch of notice text, and the way the document marked it up. */
data class NoticeRun(val text: String, val kind: NoticeRunKind = NoticeRunKind.Plain)

enum class NoticeRunKind { Plain, Code, Emphasis }

/**
 * The inline markup the Licence notice uses, turned into runs a screen can style: `code spans`,
 * `**bold**`, `*emphasis*` and `[links](targets)`.
 *
 * Links become their label, because the targets in this document are repository paths that a phone
 * cannot open; the words of the notice stay the words that are committed. Markup that does not close
 * is left as the text it is, rather than swallowing the rest of the line.
 */
object NoticeMarkup {

    fun runs(text: String): List<NoticeRun> {
        val runs = mutableListOf<NoticeRun>()
        val plain = StringBuilder()

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                runs += NoticeRun(plain.toString())
                plain.clear()
            }
        }

        var index = 0
        while (index < text.length) {
            when (val char = text[index]) {
                '`' -> {
                    val close = text.indexOf('`', index + 1)
                    if (close < 0) {
                        plain.append(char)
                        index++
                    } else {
                        flushPlain()
                        runs += NoticeRun(text.substring(index + 1, close), NoticeRunKind.Code)
                        index = close + 1
                    }
                }

                '*' -> {
                    val bold = text.startsWith("**", index) && text.indexOf("**", index + 2) > 0
                    if (bold) {
                        val close = text.indexOf("**", index + 2)
                        flushPlain()
                        runs += NoticeRun(text.substring(index + 2, close), NoticeRunKind.Emphasis)
                        index = close + 2
                    } else {
                        val close = text.indexOf('*', index + 1)
                        if (close < 0) {
                            plain.append(char)
                            index++
                        } else {
                            flushPlain()
                            runs += NoticeRun(text.substring(index + 1, close), NoticeRunKind.Emphasis)
                            index = close + 1
                        }
                    }
                }

                '[' -> {
                    val label = text.indexOf(']', index + 1)
                    val open = if (label >= 0) text.indexOf('(', label + 1) else -1
                    val close = if (open == label + 1) text.indexOf(')', open + 1) else -1
                    if (close < 0) {
                        plain.append(char)
                        index++
                    } else {
                        flushPlain()
                        // A link's label can carry markup of its own, e.g. a code span naming a path.
                        runs += runs(text.substring(index + 1, label))
                        index = close + 1
                    }
                }

                else -> {
                    plain.append(char)
                    index++
                }
            }
        }
        flushPlain()
        return runs
    }
}
