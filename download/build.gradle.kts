plugins { id("nyxel.android.library") }

// DownloadController on WorkManager, DownloadWorker, EngineUpdateWorker, notifications.
dependencies {
    implementation(project(":core"))
    implementation(project(":ui"))
    implementation(libs.androidx.work.runtime)
}
