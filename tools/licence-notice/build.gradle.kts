plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

dependencies {
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

// Paths in and out of the generated notice. The document itself lives with the app's other
// documentation because it is the app's record, not the tool's; the model section and the licence
// overrides live here because they are this tool's hand-maintained input.
private val committedNotice = rootProject.file("app/docs/THIRD-PARTY-NOTICES.md")
private val modelSection = rootProject.file("tools/licence-notice/model-notices.md")
private val licenceOverrides = rootProject.file("tools/licence-notice/licence-overrides.tsv")
private val resolvedComponents = project(":app").layout.buildDirectory.file("licence-notice/components.tsv")

tasks.register<JavaExec>("generate") {
    group = "documentation"
    description = "Regenerates the committed Licence notice from the resolved dependency graph."
    dependsOn(":app:licenceComponents")
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.chesssnap.licencenotice.MainKt"
    args(
        "--components", resolvedComponents.get().asFile.absolutePath,
        "--models", modelSection.absolutePath,
        "--overrides", licenceOverrides.absolutePath,
        "--doc", committedNotice.absolutePath,
    )
}

tasks.register<JavaExec>("verify") {
    group = "verification"
    description = "Fails when the committed Licence notice no longer matches the resolved dependency graph."
    dependsOn(":app:licenceComponents")
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.chesssnap.licencenotice.MainKt"
    args(
        "--components", resolvedComponents.get().asFile.absolutePath,
        "--models", modelSection.absolutePath,
        "--overrides", licenceOverrides.absolutePath,
        "--doc", committedNotice.absolutePath,
        "--check",
    )
}
