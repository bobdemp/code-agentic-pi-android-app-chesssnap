import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.testing.Test
import org.w3c.dom.Element

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.chesssnap"

    // API 37 is the only platform installed here (37.0 and 37.1); Compose 1.13 needs 37.1.
    // compileSdk never leaves 37, so a build needs no SDK download (ADR-0004).
    compileSdk = 37
    compileSdkMinor = 1
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.chesssnap"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":chess-core"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.core)

    // The camera route: CameraX's live preview and a still taken into memory (ADR-0008).
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // The seam and the Scan->Confirm path are plain Kotlin, so they test in milliseconds on a JVM.
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.kotlinx.coroutines.test)
    // Reads the spike harness's recorded results in SpikeHarnessTest.
    testImplementation(libs.json)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)

    // Screens are tested on a device, driven through the fake recogniser rather than stubbing platform APIs.
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // SpikeHarnessTest reads the fixture photographs and recorded results from here; resolve it
    // from the repository root so the test does not depend on the process working directory.
    systemProperty("spike.dir", rootProject.file("tools/recogniser-spike").absolutePath)
    // LicenceNoticeTest reads the committed notice this module shows, from the same place the copy
    // into assets takes it.
    systemProperty("licence.notice.dir", layout.projectDirectory.dir("docs").asFile.absolutePath)
}

/**
 * Puts the committed Licence notice into the app's assets, so the screen reads the same bytes the
 * repository records rather than a second copy that could drift. AGP wires this task's output into
 * every variant's assets below, which is what carries the task dependency into the asset merge.
 */
abstract class CopyLicenceNotice : DefaultTask() {

    @get:InputFile
    abstract val notice: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun copy() {
        val destination = outputDirectory.get().asFile
        destination.mkdirs()
        notice.get().asFile.copyTo(destination.resolve("THIRD-PARTY-NOTICES.md"), overwrite = true)
    }
}

val syncLicenceNotice = tasks.register<CopyLicenceNotice>("syncLicenceNotice") {
    group = "documentation"
    description = "Puts the committed Licence notice into the app's assets."
    notice.set(layout.projectDirectory.file("docs/THIRD-PARTY-NOTICES.md"))
    outputDirectory.set(layout.buildDirectory.dir("generated/licence-notice/assets"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(syncLicenceNotice, CopyLicenceNotice::outputDirectory)
    }
}

/**
 * Writes the resolved dependency graph the Licence notice is generated from: one row per component the
 * release APK actually contains — coordinate, version, the licence its own published metadata states,
 * and where it came from. `:tools:licence-notice:generate` turns this into the document; CI runs its
 * `verify` sibling and refuses a committed notice that no longer matches it.
 *
 * Deliberately no declared outputs: a cached graph file would let that check pass against a dependency
 * set the build no longer has, which is the one thing the notice exists to prevent.
 */
val licenceComponents = tasks.register("licenceComponents") {
    group = "documentation"
    description = "Writes the resolved :app release runtime classpath, with licences, as TSV."

    doLast {
        val destination = layout.buildDirectory.file("licence-notice/components.tsv").get().asFile
        val artifacts = configurations.getByName("releaseRuntimeClasspath")
            .incoming.artifactView { }.artifacts.artifacts
        val pomFacts = mutableMapOf<String, PomFacts>()

        val rows = artifacts.mapNotNull { artifact ->
            when (val id = artifact.id.componentIdentifier) {
                // The app's own modules are in the graph too, and ship in the APK. Their licence is
                // ADR-0001's decision about our own source, not something metadata has to state.
                is ProjectComponentIdentifier -> "${id.projectPath}\tin-tree\tApache-2.0\tthis repository"

                is ModuleComponentIdentifier -> {
                    val facts = pomFacts.getOrPut("${id.group}:${id.module}:${id.version}") {
                        pomFacts(id.group, id.module, id.version)
                    }
                    "${id.group}:${id.module}\t${id.version}\t${facts.licences.joinToString("; ")}\t${facts.source}"
                }

                else -> null
            }
        }.distinct().sorted()

        destination.parentFile.mkdirs()
        destination.writeText(rows.joinToString("\n", postfix = "\n"))
        logger.lifecycle("${rows.size} shipped components written to $destination")
    }
}

/** What a published POM states about itself, as the Licence notice needs it. */
data class PomFacts(val licences: List<String>, val source: String)

/**
 * The licence and home page a component's own published POM states. Read from the POM rather than
 * assumed from the group id: what a library is licensed under is a fact about the artefact, and a
 * guessed Apache-2.0 is exactly the kind of quiet staleness the notice exists to prevent. A component
 * whose POM states nothing is left blank, so generation fails and a human has to say.
 */
fun Project.pomFacts(group: String, module: String, version: String): PomFacts {
    val pom = try {
        configurations.detachedConfiguration(dependencies.create("$group:$module:$version@pom"))
            .apply { isTransitive = false }
            .resolve()
            .single()
    } catch (failure: Exception) {
        // Not the same thing as a POM that states no licence: this is a build that cannot see the
        // metadata at all, and recording it by hand would hide the difference.
        throw IllegalStateException(
            "could not read the POM for $group:$module:$version, so its licence is unknown " +
                "(${failure.message}). Check that the module publishes a POM and that the build can " +
                "resolve it; a component whose metadata cannot be read is a question for a human.",
            failure,
        )
    }

    val document = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = false }
        .newDocumentBuilder()
        .parse(pom)
    val root = document.documentElement

    val licences = root.child("licenses").children("license").mapNotNull { license ->
        license.child("name")?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }
    val source = listOfNotNull(root.child("url"), root.child("scm")?.child("url"))
        .map { it.textContent.trim() }
        .firstOrNull { it.startsWith("http") }
        .orEmpty()

    return PomFacts(licences, source)
}

private fun Element?.child(tag: String): Element? =
    this?.childNodes?.let { nodes ->
        (0 until nodes.length).map { nodes.item(it) }.firstOrNull { it.nodeName == tag } as? Element
    }

private fun Element?.children(tag: String): List<Element> =
    this?.childNodes?.let { nodes ->
        (0 until nodes.length).map { nodes.item(it) }.filterIsInstance<Element>().filter { it.nodeName == tag }
    }.orEmpty()
