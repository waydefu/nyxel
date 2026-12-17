// :app only: the single assembly point (manual wiring in AppGraph, no DI framework).
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Shared by every Android module. AGP 9 compiles Kotlin itself: never apply org.jetbrains.kotlin.android.
val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()

android {
    namespace = "io.github.waydefu.nyxel"

    // 37.2, not 36: the Compose 1.13 stack refuses to compile against anything below 37. targetSdk stays 36.
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 33 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // docs/ARCHITECTURE.md §8: warnings are errors, no baseline. CI prints the text reports when lint fails.
    lint {
        warningsAsErrors = true
        abortOnError = true
        textReport = true
        textOutput = layout.buildDirectory.file("reports/lint-results.txt").get().asFile
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all { it.useJUnitPlatform() }
    }
    defaultConfig {
        applicationId = "io.github.waydefu.nyxel"
        targetSdk = 36
        // youtubedl-android ships Python/ffmpeg as native libs; only arm64 is published (SPEC §1).
        ndk { abiFilters += "arm64-v8a" }
    }
    buildFeatures { compose = true }
    // The bundled Python/ffmpeg are executed from the extracted lib dir (youtubedl-android README).
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    "testImplementation"(lib("junit-jupiter"))
    "testRuntimeOnly"(lib("junit-platform-launcher"))
    "testImplementation"(lib("kotlinx-coroutines-test"))
}
