plugins { id("nyxel.android.application") }

// Release signing (SPEC §1: signed APKs on GitHub Releases). The key never enters the repo: it is supplied through
// environment variables, by .github/workflows/release.yml from repository secrets, or by the maintainer's shell.
// Without NYXEL_KEYSTORE_FILE the release build stays unsigned, which is what ci.yml builds and checks.
val releaseKeystore = providers.environmentVariable("NYXEL_KEYSTORE_FILE").orNull

android {
    defaultConfig {
        // Bump both for every release; the tag must be v<versionName> (release.yml checks it).
        versionCode = 1
        versionName = "0.1.0"
    }
    if (releaseKeystore != null) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystore)
                // PKCS12 keystores use one password for the store and the key.
                storePassword = providers.environmentVariable("NYXEL_KEYSTORE_PASSWORD").get()
                keyPassword = storePassword
                keyAlias = providers.environmentVariable("NYXEL_KEY_ALIAS").orElse("nyxel").get()
            }
        }
        buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("release") } }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":ui"))
    implementation(project(":engine-ytdlp"))
    implementation(project(":data"))
    implementation(project(":download"))
    implementation(project(":feature-share"))
    implementation(project(":feature-library"))
    implementation(project(":feature-settings"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime)
    debugImplementation(project(":testing"))
}
