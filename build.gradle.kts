plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}

// The Licence notice is generated from the resolved dependency graph, and checked so it cannot
// quietly go stale (ADR-0001). These aliases are the documented commands; the work happens in
// :app (which resolves the graph) and :tools:licence-notice (which writes the document).
tasks.register("licenceNotice") {
    group = "documentation"
    description = "Regenerates app/docs/THIRD-PARTY-NOTICES.md from the resolved dependency graph."
    dependsOn(":tools:licence-notice:generate")
}

tasks.register("checkLicenceNotice") {
    group = "verification"
    description = "Fails when the committed Licence notice no longer matches the resolved dependency graph."
    dependsOn(":tools:licence-notice:verify")
}
