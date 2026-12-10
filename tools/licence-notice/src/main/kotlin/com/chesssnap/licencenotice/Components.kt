package com.chesssnap.licencenotice

/** One dependency the built release APK actually contains, as the `:app` build resolved it. */
data class ShippedComponent(
    val coordinate: String,
    val version: String,
    /** The licence names the component's own published metadata states, before any normalisation. */
    val licences: List<String>,
    /** Where the component came from, as its metadata states it; empty when metadata is silent. */
    val source: String,
)

/** A licence a human has decided, for a component whose own metadata states none. */
data class ComponentOverride(
    val licence: String,
    val source: String,
)

/**
 * The resolved dependency graph, as `:app:licenceComponents` writes it: one tab-separated row per
 * shipped component — `coordinate, version, licence names, source` — with blank lines and `#`
 * comments ignored. A licence column lists several names separated by `;`, because a component may
 * be published under more than one. Fields hold one line each; the writer replaces tabs and
 * newlines, and nothing here guesses what an unrepresentable field meant.
 */
object Components {

    private const val COLUMNS = "coordinate, version, licence, source"

    fun parse(tsv: String): List<ShippedComponent> =
        tsv.lineSequence().mapIndexedNotNull { index, line ->
            if (line.isBlank() || line.trimStart().startsWith("#")) return@mapIndexedNotNull null

            val cells = line.split('\t')
            require(cells.size >= 3) {
                "resolved dependency graph line ${index + 1}: expected '$COLUMNS': $line"
            }

            ShippedComponent(
                coordinate = cells[0].trim(),
                version = cells[1].trim(),
                licences = cells[2].split(';').map { it.trim() }.filter { it.isNotEmpty() },
                source = cells.getOrElse(3) { "" }.trim(),
            )
        }.toList()

    /**
     * The hand-maintained overrides, one tab-separated row per component:
     * `coordinate, licence, source`, where the source may be left empty.
     */
    fun parseOverrides(tsv: String): Map<String, ComponentOverride> =
        tsv.lineSequence().mapIndexedNotNull { index, line ->
            if (line.isBlank() || line.trimStart().startsWith("#")) return@mapIndexedNotNull null

            val cells = line.split('\t')
            require(cells.size >= 2) {
                "licence overrides line ${index + 1}: expected 'coordinate, licence, source': $line"
            }
            cells[0].trim() to ComponentOverride(
                licence = cells[1].trim(),
                source = cells.getOrElse(2) { "" }.trim(),
            )
        }.toMap()
}
