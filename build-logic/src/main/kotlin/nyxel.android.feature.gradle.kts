// A screen module: Android library + Compose. Features may depend only on :core and :ui (docs/ARCHITECTURE.md §2).
plugins { id("nyxel.android.compose") }

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()

dependencies {
    "implementation"(project(":core"))
    "implementation"(project(":ui"))
    "implementation"(platform(lib("compose-bom")))
    "implementation"(lib("compose-ui"))
    "implementation"(lib("compose-material3"))
    "implementation"(lib("compose-ui-tooling-preview"))
    "debugImplementation"(lib("compose-ui-tooling"))
    "implementation"(lib("androidx-lifecycle-viewmodel-compose"))
    "implementation"(lib("androidx-lifecycle-runtime-compose"))
}
