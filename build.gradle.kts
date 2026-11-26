// AGP 9 compiles Kotlin by itself (built-in Kotlin), so the Kotlin Android plugin is never applied
// to a module. It is declared here only to pin the Kotlin Gradle plugin to the catalog version,
// which must match the Compose compiler and serialization plugins.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}
