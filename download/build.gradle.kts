plugins { id("nyxel.android.library") }

// DownloadController on WorkManager, DownloadWorker, DownloadReconciler, notifications.
dependencies {
    implementation(project(":core"))
    implementation(project(":ui"))
    implementation(libs.androidx.work.runtime)
    testImplementation(project(":testing"))
}
