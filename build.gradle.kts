// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    dependencies {
        // Ghim Kotlin Gradle Plugin thay bản 2.2.10 đi kèm AGP 9.4.1 (Firebase BoM 35.3.0 cần Kotlin >= 2.4)
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.maps.secrets) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
    alias(libs.plugins.ktlint) apply false
}
val sourceCompatibility by extra(JavaVersion.VERSION_17)
