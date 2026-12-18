import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.testing.Test
import org.w3c.dom.Element

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/** What `keystore.properties` states, once it states everything a release build needs. */
data class UploadSigning(
    val storeFile: File,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

/** The release signing material, or why the build cannot sign a release. */
sealed interface UploadSigningSetup {
    data class Ready(val signing: UploadSigning) : UploadSigningSetup
    data class Missing(val reason: String) : UploadSigningSetup
}

/**
 * Reads the gitignored `keystore.properties` at the repository root (ADR-0006).
 *
 * The file, not Gradle, is where the path and passwords live: no secret is ever in this build, and a
 * checkout without it is a normal checkout, not a broken one. A release build is the case that must
 * stop, which `requireReleaseSigning` does — never with the debug key standing in, because a release
 * signed with the wrong key is worse than no release.
 */
fun Project.uploadSigningSetup(): UploadSigningSetup {
    val propertiesFile = rootProject.file("keystore.properties")
    val handover = rootProject.file("app/docs/RELEASE.md")
    val hint = "See $handover for the one-time keystore step and its custody."
    if (!propertiesFile.isFile) {
        return UploadSigningSetup.Missing(
            "no keystore.properties at $propertiesFile, so a release would be unsigned. " +
                "A release signed with the wrong key is worse than no release. $hint",
        )
    }

    val properties = Properties()
    propertiesFile.inputStream().use(properties::load)
    fun stated(key: String) = properties.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }

    val absent = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").filter { stated(it) == null }
    if (absent.isNotEmpty()) {
        return UploadSigningSetup.Missing(
            "$propertiesFile does not state ${absent.joinToString()}. $hint",
        )
    }

    val storeFile = resolveStoreFile(stated("storeFile")!!)
    if (!storeFile.isFile) {
        return UploadSigningSetup.Missing(
            "$propertiesFile names $storeFile, which is not a file. The keystore stays outside " +
                "this repository and must be backed up: without it the owner cannot sign an update. $hint",
        )
    }

    return UploadSigningSetup.Ready(
        UploadSigning(
            storeFile = storeFile,
            storePassword = stated("storePassword")!!,
            keyAlias = stated("keyAlias")!!,
            keyPassword = stated("keyPassword")!!,
        ),
    )
}

/**
 * A `storeFile` is absolute, relative to the repository root, or starts with `~` for the owner's home;
 * the keystore lives outside the repository, so an absolute path is the normal case.
 */
fun Project.resolveStoreFile(value: String): File {
    val home = System.getProperty("user.home")
    val expanded = when {
        value == "~" -> home
        value.startsWith("~/") -> home + value.removePrefix("~")
        else -> value
    }
    return if (File(expanded).isAbsolute) File(expanded) else rootProject.file(expanded)
}

val uploadSigningSetup = rootProject.uploadSigningSetup()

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

    // No signingConfig called "release" when the keystore is absent: the release build type then has
    // nothing to sign with, and requireReleaseSigning stops the build before packaging.
    signingConfigs {
        (uploadSigningSetup as? UploadSigningSetup.Ready)?.let { ready ->
            create("release") {
                storeFile = ready.signing.storeFile
                storePassword = ready.signing.storePassword
                keyAlias = ready.signing.keyAlias
                keyPassword = ready.signing.keyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            // Explicitly null rather than inherited: the debug key never stands in for the upload key.
            signingConfig = (uploadSigningSetup as? UploadSigningSetup.Ready)
                ?.let { signingConfigs.getByName("release") }
        }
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
    implementation(libs.androidx.compose.material.icons.core)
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

    // The recogniser behind the seam (ADR-0010): OpenCV finds the board and its grid, ONNX Runtime runs
    // the whole-board piece detector and the trained corner model. Nothing above `recognition` sees any
    // of them.
    implementation(libs.opencv)
    implementation(libs.onnxruntime.android)

    // The seam and the Scan->Confirm path are plain Kotlin, so they test in milliseconds on a JVM.
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.kotlinx.coroutines.test)
    // Reads the spike harness's recorded results in SpikeHarnessTest.
    testImplementation(libs.json)
    // The recogniser's own tests run the real pipeline on the desktop builds of the same two natives
    // the app ships, so a geometry change is measured in seconds instead of on an emulator.
    testImplementation(libs.opencv.desktop)
    testImplementation(libs.onnxruntime)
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
    // BoardGeometryTest reads the photograph issue #29 named, from the repository root. ExamplePhotoTest
    // reads the same board through the owner's fixture set, which names it from the repository root.
    systemProperty("example.pics.dir", rootProject.file("example_pics").absolutePath)
    // The real-pipeline report renders a flat Digital board from the artwork the app ships, and
    // BoardArtTest reads the sprites themselves. They are read as files rather than through the test's
    // resources, so the task has to name the directory as an input: without it a regenerated sprite
    // leaves a stale result in place, which is the one way a mismatched set can pass unseen (#51).
    systemProperty("board.art.dir", layout.projectDirectory.dir("src/main/res/drawable-nodpi").asFile.absolutePath)
    inputs.dir(layout.projectDirectory.dir("src/main/res/drawable-nodpi"))
        .withPropertyName("boardArtwork")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // The owner's fixture set lives beside the spike's, and its files are named from the repository root
    // so a board the owner supplies can stay where it was committed (example_pics/, or tools/owner-fixtures/).
    systemProperty("owner.fixtures.dir", rootProject.file("tools/owner-fixtures").absolutePath)
    systemProperty("repository.root", rootProject.projectDir.absolutePath)
    // The manifest is what names the boards, their permission and what the set still awaits, and it is
    // read at run time rather than through the classpath. Named as an input for the same reason the
    // artwork is: without it a board added, or a permission written, leaves the last report in place —
    // claiming what the set no longer says, which is the one way a stale record passes unseen.
    inputs.file(rootProject.file("tools/owner-fixtures/manifest.json"))
        .withPropertyName("ownerFixturesManifest")
    // The boards themselves: a board's bytes are what the manifest pins, so a re-cropped photograph has
    // to fail the pin rather than be measured as if it were the one recorded.
    inputs.dir(rootProject.file("example_pics"))
        .withPropertyName("ownerPhotographs")
        .withPathSensitivity(PathSensitivity.RELATIVE)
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
        variant.sources.assets?.addGeneratedSourceDirectory(syncRecogniserModels, SyncRecogniserModels::outputDirectory)
        variant.androidTest?.sources?.assets
            ?.addGeneratedSourceDirectory(syncSpikeFixtures, Sync::getDestinationDirectory)
    }
}

/**
 * Puts the recogniser's weight files into the app's assets, and refuses any file whose SHA-256 is not
 * pinned in `tools/recogniser-spike/model-pins.tsv`.
 *
 * Both weight files — the corner model and the whole-board piece detector — are committed at
 * `tools/recogniser-spike/models`, so a fresh clone's every variant —
 * the debug APK CI hands out included — carries them, and the app reads photos with them (ADR-0010). The
 * source is that directory, or the one named by `-Pchesssnap.models.dir=` for a build pointed somewhere
 * else. A build without them falls back to the fake recogniser, and says so on screen; `requireArmedDebugApk`
 * and `requireRecogniserModels` are where a build that lost them stops instead. A directory that answers
 * to a pinned name without holding the file is not that fallback — a half set, or a symlink whose weight
 * a reboot took away, would build the fake while the checkout believes it has the real recogniser — so it
 * is refused, and the refusal says what is at each name.
 */
abstract class SyncRecogniserModels @Inject constructor() : DefaultTask() {

    companion object {
        /**
         * The property that points a build at a directory of weights.
         *
         * Spelled once because it is read here and named in three messages, two in this file and one in
         * `requireRecogniserModels`. Gradle ignores a `-P` property nothing reads, so a misspelling in a
         * message repeats the failure it was printed to explain.
         */
        const val MODELS_DIR_PROPERTY = "chesssnap.models.dir"
    }

    @get:InputDirectory
    @get:Optional
    abstract val source: DirectoryProperty

    @get:InputFile
    abstract val pins: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun sync() {
        val destination = outputDirectory.get().asFile
        destination.deleteRecursively()
        // AGP takes the directory the task writes to as the assets root, so the weights go in a
        // `models/` directory under it and land at `assets/models/…` in the APK.
        destination.resolve("models").mkdirs()

        val pinned = pins.get().asFile.readLines()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .associate { row ->
                val columns = row.split('\t')
                columns[0] to columns[1]
            }

        val directory = source.orNull?.asFile ?: return saysFake(null)
        val present = pinned.keys.filter { directory.resolve(it).isFile }
        // Why each pinned file that is not usable is not usable, in the terms of what is actually there:
        // a file that was never fetched, and a symlink into `/tmp` whose target a reboot took away, are
        // not the same problem, and `not in <this directory>` is what `ls` contradicts for the second.
        val reasons = (pinned.keys - present.toSet()).associateWith { whyUnusable(directory.resolve(it)) }
        // A name the directory answers to without holding a readable file is not "no weights in this
        // checkout": it is a checkout that means to have them. Refusing is the point — a build that
        // quietly swapped in the fake is the trap this task exists to catch. Only a directory with
        // nothing pinned in it at all is the fallback case.
        val answered = reasons.keys.any {
            Files.exists(directory.resolve(it).toPath(), LinkOption.NOFOLLOW_LINKS)
        }
        if (present.isEmpty() && !answered) return saysFake(directory)
        if (reasons.isNotEmpty()) {
            // Half a set is refused rather than copied: an APK carrying one weight file would answer
            // every Scan with the fake, which is the one thing a checkout that has them must not do
            // silently.
            throw GradleException(
                "the recogniser needs all of its weights or none: in $directory, " +
                    reasons.entries.joinToString("; ") { (file, reason) -> "$file $reason" } +
                    ". Every file pinned in ${pins.get().asFile} must be there or none of them may be " +
                    "copied; restore them from git, or train and export them again with " +
                    "tools/corner-model/train.py and tools/detector/export_detector.py, or point " +
                    "-P$MODELS_DIR_PROPERTY= at a directory that has them all.",
            )
        }

        for (file in present) {
            val bytes = directory.resolve(file).readBytes()
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            if (digest != pinned.getValue(file)) {
                throw GradleException(
                    "$file does not match its pin: ${pins.get().asFile} says ${pinned.getValue(file)}, " +
                        "the file is $digest. A weight file that is not the pinned one is not shippable; " +
                        "regenerate it and update the pin deliberately.",
                )
            }
            destination.resolve("models").resolve(file).writeBytes(bytes)
        }
        logger.lifecycle("${present.size} recogniser weight files copied into the app's assets")
    }

    /**
     * Says a build without the weights answers Scans with the fake, and where the weights would go.
     *
     * A repair rather than a normal case: the weight files are committed (ADR-0010), so a build that
     * finds none is one whose checkout lost them, and `requireArmedDebugApk` and `requireRecogniserModels`
     * refuse the APK it would otherwise produce.
     */
    private fun saysFake(directory: File?) {
        logger.lifecycle(
            "no recogniser weights in this build: the app answers Scans with the fake. " +
                "Put them in ${directory?.absolutePath ?: "(no directory)"} " +
                "(tools/corner-model/train.py and tools/detector/export_detector.py supply them) " +
                "or point -P$MODELS_DIR_PROPERTY= at them.",
        )
    }

    /**
     * Why the pinned weight file at [path] cannot be used, in the terms of what is actually there.
     *
     * A path that exists but is not a regular file is almost always a symlink someone made to keep the
     * weights out of the checkout — with the weights themselves somewhere a reboot empties, such as
     * `/tmp`. Naming the target is the whole diagnosis: "not in this directory" is what `ls` contradicts.
     */
    private fun whyUnusable(path: File): String {
        val asPath = path.toPath()
        return when {
            Files.isSymbolicLink(asPath) && !Files.exists(asPath) ->
                "is a symlink to ${Files.readSymbolicLink(asPath)}, and that file is gone"
            !Files.exists(asPath) -> "is not there"
            else -> "is not a regular file"
        }
    }
}

val syncRecogniserModels = tasks.register<SyncRecogniserModels>("syncRecogniserModels") {
    group = "build"
    description = "Puts the pinned recogniser weights into the app's assets, when this checkout has them."
    source.set(
        providers.gradleProperty(SyncRecogniserModels.MODELS_DIR_PROPERTY)
            .map { path ->
                val directory = rootProject.layout.projectDirectory.dir(path)
                // A directory named on the command line has to be there: a mistyped path would otherwise
                // read as a checkout that chose to build the fake, which is the guess this property
                // exists to spare the reader. The default below may be absent; a name may not.
                if (!directory.asFile.isDirectory) {
                    throw GradleException(
                        "-P${SyncRecogniserModels.MODELS_DIR_PROPERTY}=$path is not a directory, so this " +
                            "build cannot read the recogniser's weights from it. Point it at the directory " +
                            "that holds the files pinned in tools/recogniser-spike/model-pins.tsv, or " +
                            "leave it unset to build the fake recogniser.",
                    )
                }
                directory
            }
            .orElse(rootProject.layout.projectDirectory.dir("tools/recogniser-spike/models"))
            // Absent rather than wrong when the directory is not there at all: a checkout without the
            // weights is the normal case, not a broken build.
            .filter { directory -> directory.asFile.isDirectory },
    )
    pins.set(rootProject.layout.projectDirectory.file("tools/recogniser-spike/model-pins.tsv"))
    outputDirectory.set(layout.buildDirectory.dir("generated/recogniser-models/assets"))
}

/**
 * Refuses a release build that would ship without the recogniser's weights.
 *
 * The files are committed, so a release finds them and this gate passes; it stays because a release that
 * answers every photo with a stand-in board is worse than one that does not exist, and because
 * `-Pchesssnap.models.dir=` can point a build at a directory that has none (ADR-0010). A debug build is
 * held to the same rule once it has been packaged: `requireArmedDebugApk` reads the APK itself.
 */
val requireRecogniserModels = tasks.register("requireRecogniserModels") {
    group = "verification"
    description = "Fails a release build that would ship without the recogniser's weights."
    dependsOn(syncRecogniserModels)
    val models = layout.buildDirectory.dir("generated/recogniser-models/assets/models")
    val pins = rootProject.layout.projectDirectory.file("tools/recogniser-spike/model-pins.tsv")
    doLast {
        val directory = models.get().asFile
        val expected = pins.asFile.readLines()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.substringBefore('\t') }
        val absent = expected.filterNot { directory.resolve(it).isFile }
        if (absent.isNotEmpty()) {
            throw GradleException(
                "a release build must carry the recogniser's weights, and ${absent.joinToString()} " +
                    "missing. They are committed at tools/recogniser-spike/models, so a build without them " +
                    "is pointed at a directory that has none: restore them, or drop " +
                    "-P${SyncRecogniserModels.MODELS_DIR_PROPERTY}=. The Licence notice records their " +
                    "provenance and the attribution their training data requires.",
            )
        }
    }
}

// The one place a release could stop: every release variant's asset merge waits for the check.
tasks.matching { it.name.startsWith("preRelease") }.configureEach { dependsOn(requireRecogniserModels) }

/**
 * Refuses a debug build whose APK does not carry the recogniser's weights.
 *
 * The debug APK is the artefact CI hands out and the owner installs, and the weight files are
 * committed, so a fresh clone's debug build carries them — but nothing in the build used to say so, and
 * an unarmed debug APK answers every Scan with the scripted board on a phone, where it is
 * indistinguishable from a recogniser that reads nothing. So the packaging is followed by a read of the
 * APK itself: every pinned file has to be inside it, at `assets/models/`, or this fails. That is the
 * proof, taken from the artefact rather than from a human opening it.
 *
 * It runs as `packageDebug`'s finalizer, not as one of its dependencies: the APK does not exist until
 * packaging has finished. `packageDebug` is what every route to a debug APK goes through — `assembleDebug`,
 * `installDebug` from an IDE, and the instrumented suite — so the proof covers the artefact the owner
 * installs, not only the one CI hands out. It declares no outputs, so it never short-circuits a build.
 */
abstract class RequireArmedDebugApk @Inject constructor() : DefaultTask() {

    @get:Optional
    @get:InputFile
    abstract val apk: RegularFileProperty

    @get:InputFile
    abstract val pins: RegularFileProperty

    @TaskAction
    fun verify() {
        val file = apk.orNull?.asFile
        if (file == null || !file.isFile) {
            throw GradleException(
                "there is no debug APK at ${file ?: "(this build declares none)"}, so this build cannot " +
                    "say whether it carries the recogniser's weights. `packageDebug` writes that file; a " +
                    "build that packaged no APK has nothing to hand out. If this build now writes its " +
                    "APKs elsewhere — an ABI split, say — point this task at them rather than dropping the " +
                    "check.",
            )
        }

        val expected = pins.get().asFile.readLines()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.substringBefore('\t') }
        val entries = ZipFile(file).use { zip -> zip.entries().asSequence().map { it.name }.toSet() }
        val absent = expected.filterNot { "assets/models/$it" in entries }
        if (absent.isNotEmpty()) {
            throw GradleException(
                "the debug APK carries no recogniser weights, so every Scan it answers is the scripted " +
                    "board: ${absent.joinToString()} missing from assets/models/ in ${file.name}. The pinned " +
                    "files are committed at tools/recogniser-spike/models, so a build that has lost them is " +
                    "a checkout problem, not a build option: restore them " +
                    "(tools/corner-model/train.py and tools/detector/export_detector.py), or point " +
                    "-P${SyncRecogniserModels.MODELS_DIR_PROPERTY}= at a directory that holds them all.",
            )
        }
        logger.lifecycle("the debug APK carries every pinned recogniser weight")
    }
}

val requireArmedDebugApk = tasks.register<RequireArmedDebugApk>("requireArmedDebugApk") {
    group = "verification"
    description = "Fails a debug build whose APK does not carry the recogniser's weights."
    apk.set(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
    pins.set(rootProject.layout.projectDirectory.file("tools/recogniser-spike/model-pins.tsv"))
}

// The check follows packaging, because an APK is only proved armed once it exists: every route that
// packages the debug APK, CI's and an IDE's included, waits for it and fails with it.
tasks.matching { it.name == "packageDebug" }.configureEach { finalizedBy(requireArmedDebugApk) }

/**
 * Refuses a release build that would be unsigned.
 *
 * Every route that packages a release waits here, including `assembleRelease` and `bundleRelease`
 * invoked directly: the keystore is not optional, and an unsigned file in `build/outputs` is the one
 * thing this check exists to make impossible.
 */
val requireReleaseSigning = tasks.register("requireReleaseSigning") {
    group = "verification"
    description = "Fails a release build that would be unsigned instead of signed with the upload keystore."
    doLast {
        when (val setup = rootProject.uploadSigningSetup()) {
            is UploadSigningSetup.Missing -> throw GradleException(setup.reason)
            is UploadSigningSetup.Ready -> Unit
        }
    }
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(requireReleaseSigning) }

/** The fixture photographs the instrumented accuracy test reads, taken from the spike's own set. */
val syncSpikeFixtures = tasks.register<Sync>("syncSpikeFixtures") {
    group = "build"
    description = "Puts the spike's fixture photographs into the instrumented test's assets."
    // Same rule as the weights: the directory registered with AGP is the assets root, so the photographs
    // go in a `fixtures/` directory under it and land at `assets/fixtures/…` in the test APK.
    into(layout.buildDirectory.dir("generated/spike-fixtures/androidTestAssets"))
    into("fixtures") {
        from(rootProject.file("tools/recogniser-spike/fixtures")) { include("*.jpg") }
        // The manifest is the fixtures' expected Positions, and it lives beside them, not in their folder.
        from(rootProject.file("tools/recogniser-spike/manifest.json"))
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

    // Its work is to resolve the release classpath and read every shipped module's POM at execution
    // time, which a configured build cannot carry (a Configuration is not serializable). Declaring
    // that here keeps the notice check working: Gradle runs a build including this task without the
    // configuration cache, where every other task in the build is compatible with it.
    notCompatibleWithConfigurationCache(
        "It resolves the release runtime classpath and reads each module's POM at execution time.",
    )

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
