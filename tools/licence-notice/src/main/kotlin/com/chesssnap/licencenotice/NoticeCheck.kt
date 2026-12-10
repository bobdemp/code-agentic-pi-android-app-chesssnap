package com.chesssnap.licencenotice

/**
 * Whether the committed notice still says what the resolved dependency graph says.
 *
 * A difference is reported by its first line, because that is the one a maintainer has to look at;
 * line endings are normalised first, since a checkout that rewrites them changes nothing about the
 * notice.
 */
object NoticeCheck {

    fun difference(committed: String, generated: String): String? {
        val committedLines = committed.replace("\r\n", "\n").lines()
        val generatedLines = generated.replace("\r\n", "\n").lines()

        for (index in 0 until maxOf(committedLines.size, generatedLines.size)) {
            val before = committedLines.getOrNull(index)
            val after = generatedLines.getOrNull(index)
            if (before != after) {
                return "first difference at line ${index + 1}:\n" +
                    "  committed: ${before ?: "<end of file>"}\n" +
                    "  resolved:  ${after ?: "<end of file>"}"
            }
        }

        return null
    }
}
