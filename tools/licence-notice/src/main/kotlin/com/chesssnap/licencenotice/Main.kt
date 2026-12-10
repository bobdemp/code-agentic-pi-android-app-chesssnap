package com.chesssnap.licencenotice

import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.system.exitProcess

private const val USAGE = """usage: licence-notice --components <graph.tsv> --models <models.md> --doc <notice.md>
                          [--overrides <overrides.tsv>] [--check]

  --components  the resolved dependency graph, as :app:licenceComponents writes it
  --models      the hand-maintained model section (tools/licence-notice/model-notices.md)
  --doc         the committed Licence notice
  --overrides   licences a human decided for components whose metadata states none
  --check       compare instead of write; a difference is a failure
"""

fun main(args: Array<String>) {
    exitProcess(runNotice(args.toList(), System.out, System.err))
}

/**
 * The command `./gradlew licenceNotice` and `./gradlew checkLicenceNotice` run, and the command CI
 * runs to refuse a notice that has gone stale. It returns the exit status rather than exiting, so the
 * check itself is tested the same way it is used.
 */
fun runNotice(args: List<String>, out: PrintStream, err: PrintStream): Int {
    val options = Options.parse(args)
    if (options == null) {
        err.print(USAGE)
        return 2
    }

    val componentsFile = options.components
    val modelsFile = options.models
    if (!Files.exists(componentsFile)) {
        err.println("no resolved dependency graph at $componentsFile: run ./gradlew :app:licenceComponents")
        return 1
    }
    if (!Files.exists(modelsFile)) {
        err.println("no model section at $modelsFile: it is committed, so this is a broken checkout")
        return 1
    }

    val document = try {
        NoticeDocument.render(
            components = Components.parse(Files.readString(componentsFile)),
            modelSection = Files.readString(modelsFile),
            overrides = options.overrides
                ?.takeIf { Files.exists(it) }
                ?.let { Components.parseOverrides(Files.readString(it)) }
                ?: emptyMap(),
        )
    } catch (failure: IllegalArgumentException) {
        err.println(failure.message)
        return 1
    }

    if (!options.check) {
        Files.createDirectories(options.doc.toAbsolutePath().parent)
        Files.writeString(options.doc, document)
        out.println("wrote ${options.doc}")
        return 0
    }

    if (!Files.exists(options.doc)) {
        err.println("${options.doc} does not exist. Generate it with `./gradlew licenceNotice`.")
        return 1
    }

    val difference = NoticeCheck.difference(Files.readString(options.doc), document)
    if (difference != null) {
        err.println("${options.doc} is out of date with the resolved dependency graph.")
        err.println(difference)
        err.println("Regenerate it with `./gradlew licenceNotice` and commit the result.")
        return 1
    }

    out.println("${options.doc} matches the resolved dependency graph.")
    return 0
}

private class Options(
    val components: Path,
    val models: Path,
    val doc: Path,
    val overrides: Path?,
    val check: Boolean,
) {

    companion object {
        fun parse(args: List<String>): Options? {
            val values = mutableMapOf<String, String>()
            var check = false
            var index = 0

            while (index < args.size) {
                val flag = args[index]
                if (flag == "--check") {
                    check = true
                    index++
                    continue
                }
                val value = args.getOrNull(index + 1) ?: return null
                if (flag !in setOf("--components", "--models", "--doc", "--overrides")) return null
                values[flag] = value
                index += 2
            }

            val components = values["--components"] ?: return null
            val models = values["--models"] ?: return null
            val doc = values["--doc"] ?: return null

            return Options(
                components = Paths.get(components),
                models = Paths.get(models),
                doc = Paths.get(doc),
                overrides = values["--overrides"]?.let(Paths::get),
                check = check,
            )
        }
    }
}
