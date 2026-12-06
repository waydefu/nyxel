plugins { id("nyxel.android.library") }

// The only module that may touch youtubedl-android (docs/ARCHITECTURE.md §3, "yt-dlp 怎麼隔離").
dependencies {
    implementation(project(":core"))
    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)
    implementation(libs.kotlinx.serialization.json)
}
