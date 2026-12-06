plugins { id("nyxel.jvm") }

// Fakes shared by tests and the debug build: FakeMediaEngine, InMemoryDownloadStore, sample data.
dependencies {
    api(project(":core"))
}
