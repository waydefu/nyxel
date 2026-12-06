pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "nyxel"
// Module map and allowed dependencies: docs/ARCHITECTURE.md §2, governance/module-deps.json.
include(
    ":core", ":testing", ":ui",
    ":engine-ytdlp", ":data", ":download",
    ":feature-share", ":feature-library", ":feature-settings",
    ":app",
)
