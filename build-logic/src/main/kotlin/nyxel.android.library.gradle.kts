plugins { id("com.android.library") }

// Shared by every Android module. AGP 9 compiles Kotlin itself: never apply org.jetbrains.kotlin.android.
val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()

android {
    namespace = "io.github.waydefu.nyxel." + project.name.replace('-', '.')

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
}

dependencies {
    "testImplementation"(lib("junit-jupiter"))
    "testRuntimeOnly"(lib("junit-platform-launcher"))
    "testImplementation"(lib("kotlinx-coroutines-test"))
}
