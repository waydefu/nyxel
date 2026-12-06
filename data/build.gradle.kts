plugins { id("nyxel.android.room") }

// DownloadStore, SettingsStore, MediaLibrary (MediaStore), AppLog.
dependencies {
    implementation(project(":core"))
}
