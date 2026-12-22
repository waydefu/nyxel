# Only our additions; AndroidX, Compose, WorkManager and Room bring their own rules.

# Shrink, do not rename (docs/ARCHITECTURE.md §9).
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# youtubedl-android ships no rules, and what it uses finds classes by reflection: commons-compress creates its zip extra
# fields with newInstance() (unpacking Python at first start), Jackson reads the yt-dlp release list (update). Neither can
# be covered by a JVM test, so all of it stays as it is.
-keep class com.yausername.** { *; }
-keep class org.apache.commons.** { *; }
-keep class com.fasterxml.jackson.** { *; }

# Optional parts of the two libraries above whose classes Android does not have and the APK never had:
# 7z/xz archives (org.tukaani.xz is not a dependency; the engine unpacks zip files only) and Jackson's desktop Java
# extras. Listed as R8 reported them, so a class that goes missing for another reason still fails the build.
-dontwarn java.beans.ConstructorProperties
-dontwarn java.beans.Transient
-dontwarn org.tukaani.xz.**
-dontwarn org.w3c.dom.bootstrap.DOMImplementationRegistry
