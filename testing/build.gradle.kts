plugins { id("nyxel.jvm") }

// Fakes shared by tests and the debug build: FakeMediaEngine, InMemoryDownloadStore, FakeMediaLibrary, RecordingAppLog.
dependencies {
    api(project(":core"))
}
