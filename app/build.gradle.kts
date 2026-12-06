plugins { id("nyxel.android.application") }

android {
    defaultConfig {
        versionCode = 1
        versionName = "0.1.0"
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
