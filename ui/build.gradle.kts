plugins { id("nyxel.android.compose") }

// Theme (SPEC §9 palette and fonts), shared components, FailureKind -> text.
dependencies {
    api(project(":core"))
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.material3)
}
