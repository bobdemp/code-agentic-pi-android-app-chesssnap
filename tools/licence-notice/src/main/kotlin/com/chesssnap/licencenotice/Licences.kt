package com.chesssnap.licencenotice

/**
 * Licence names as the document writes them, and the source of a component whose metadata does not
 * say where it came from.
 *
 * Metadata states a licence in whatever words its author chose — "The Apache Software License,
 * Version 2.0" and "Apache-2.0" are the same licence — so the names this table knows are written as
 * identifiers and read again at a glance. A name the table does not know is written as published:
 * a guess would be worse than a long name, in a file whose whole job is to be trustworthy.
 */
object Licences {

    private val known = listOf(
        "3-clause" to "BSD-3-Clause",
        "bsd-3" to "BSD-3-Clause",
        "new bsd" to "BSD-3-Clause",
        "revised bsd" to "BSD-3-Clause",
        "2-clause" to "BSD-2-Clause",
        "bsd-2" to "BSD-2-Clause",
        "simplified bsd" to "BSD-2-Clause",
        "cc0" to "CC0-1.0",
        "unlicense" to "Unlicense",
        "mit license" to "MIT",
        "mit licence" to "MIT",
        "boost software" to "BSL-1.0",
    )

    /** The version a licence's own words state, so a name is never written as the wrong version. */
    private val writtenVersion = Regex("""(?:version\s*|v(?:ersion)?\s*)(\d+(?:\.\d+)?)""")

    fun normalise(raw: String): String {
        val name = raw.trim()
        val lower = name.lowercase()
        if (lower.isEmpty()) return name
        if (lower == "mit") return "MIT"

        val version = writtenVersion.find(lower)?.groupValues?.get(1)

        return when {
            "apache" in lower -> "Apache-" + when {
                version == null -> "2.0"
                version.startsWith("1") -> version
                else -> "2.0"
            }

            "eclipse public" in lower -> "EPL-" + if (version == null || version.startsWith("2")) "2.0" else version
            "mozilla public" in lower -> "MPL-" + if (version == null) "2.0" else version
            else -> known.firstOrNull { (fragment, _) -> fragment in lower }?.second ?: name
        }
    }

    /** The way SPDX joins several licences, so a reader can see a component carries both. */
    fun joined(raw: List<String>): String =
        raw.map(::normalise).filter { it.isNotEmpty() }.distinct().joinToString(" AND ")

    /**
     * Where a component came from: its own home page or source repository when its metadata states
     * one, otherwise the place that artefact is published, derived from its coordinates.
     */
    fun sourceOf(component: ShippedComponent): String {
        val stated = component.source.trim()
        if (stated.isNotEmpty()) return stated

        val coordinate = component.coordinate
        if (coordinate.startsWith(":")) return "this repository"

        val group = coordinate.substringBefore(':', missingDelimiterValue = "")
        val name = coordinate.substringAfter(':', missingDelimiterValue = coordinate)
        val onGoogleMaven = group.startsWith("androidx.") || group.startsWith("com.android.") || group.startsWith("android.")
        return if (onGoogleMaven) {
            "https://maven.google.com/web/index.html#$coordinate:${component.version}"
        } else {
            "https://repo1.maven.org/maven2/${group.replace('.', '/')}/$name/${component.version}/"
        }
    }
}
