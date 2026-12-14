package com.chesssnap.licencenotice

/**
 * The Licence notice: a generated table of everything the release APK ships, followed by the
 * hand-maintained model section (ADR-0001's written record) exactly as its maintainer wrote it.
 *
 * Rendering fails rather than writing an "unknown" licence: a shipped component whose licence no one
 * has stated is a question for a human, and the answer belongs in `licence-overrides.tsv`.
 */
object NoticeDocument {

    private const val GENERATE = "./gradlew licenceNotice"
    private const val CHECK = "./gradlew checkLicenceNotice"

    private val preamble = """
        # Third-party notices

        What third-party code and models does ChessSnap ship, and under what licence? This file is the
        answer. The library table is generated from the dependency graph the build actually resolves,
        so a library that is added or removed cannot go unrecorded, and a licence that changes is
        never silent. Regenerate this file with `${GENERATE}`; CI runs `${CHECK}` and fails when the
        committed file no longer matches that graph.

        The model section at the end is maintained by hand in `tools/licence-notice/model-notices.md`.
        No dependency graph can state where a weight file came from, or which data trained it.

        ## Libraries shipped in the app

        One row per component of the `:app` release runtime classpath: everything the release APK
        contains, transitive dependencies included. A row names the package and the licence it ships
        under, and not the version it resolved at: the version is the build's business, the licence is
        this notice's. *Source* is the component's own home page where its metadata states one, and
        the place that artefact is published where it does not.

    """.trimIndent()

    fun render(
        components: List<ShippedComponent>,
        modelSection: String,
        overrides: Map<String, ComponentOverride> = emptyMap(),
    ): String {
        val resolved = components.associateBy { it.coordinate }
        val stale = overrides.keys - resolved.keys
        require(stale.isEmpty()) {
            "tools/licence-notice/licence-overrides.tsv names ${stale.sorted().joinToString(", ")}, " +
                "which the resolved dependency graph no longer contains: delete the row."
        }

        val caughtUp = resolved.values
            .filter { it.licences.any(String::isNotBlank) && overrides.containsKey(it.coordinate) }
        require(caughtUp.isEmpty()) {
            "these components now state a licence in their own metadata, so their rows in " +
                "tools/licence-notice/licence-overrides.tsv would hide it: " +
                caughtUp.map { it.coordinate }.sorted().joinToString(", ") +
                ". Delete the rows: an override is only for metadata that states nothing."
        }

        val rows = resolved.values.sortedBy { it.coordinate }.map { component ->
            val override = overrides[component.coordinate]
            listOf(
                component.coordinate,
                override?.licence?.takeIf { it.isNotBlank() } ?: Licences.joined(component.licences),
                override?.source?.takeIf { it.isNotBlank() } ?: Licences.sourceOf(component),
            ).map(::cell)
        }

        val unlicensed = rows.filter { it[1].isBlank() }.map { it[0] }
        require(unlicensed.isEmpty()) {
            "no licence is recorded for ${unlicensed.joinToString(", ")}. " +
                "State it in tools/licence-notice/licence-overrides.tsv as " +
                "'<coordinate><TAB><licence><TAB><source>', or remove the dependency."
        }

        val table = buildString {
            appendLine("| Component | Licence | Source |")
            appendLine("| --- | --- | --- |")
            rows.forEach { row -> appendLine("| ${row.joinToString(" | ")} |") }
        }

        return preamble + "\n" + table + "\n" + modelSection.trim() + "\n"
    }

    /** A markdown table cell cannot carry the table's own separators, so it never splits the row. */
    private fun cell(value: String): String = value.replace('|', '/').replace('\n', ' ').trim()
}
