// Android library with Compose enabled: :ui and every :feature-* module.
plugins {
    id("nyxel.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android { buildFeatures { compose = true } }
