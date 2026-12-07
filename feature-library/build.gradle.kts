plugins { id("nyxel.android.feature") }

// Main screen: downloading / completed tabs.
dependencies {
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(project(":testing"))
}
