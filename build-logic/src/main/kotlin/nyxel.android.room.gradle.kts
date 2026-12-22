// Android library that uses Room through KSP: :data only. The KSP plugin lives on build-logic's classpath.
plugins {
    id("nyxel.android.library")
    id("com.google.devtools.ksp")
}

// One JSON file per database version, committed: the diff shows a schema change, and migrations can be tested against it.
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    "implementation"(libs.findLibrary("room-runtime").get())
    "ksp"(libs.findLibrary("room-compiler").get())
}
