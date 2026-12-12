// Plugin versions are declared here once and applied in :app.
// First-build baseline (Akun 5, 12 Des 2026): last stable AGP 8.13.x
// patch with Gradle 8.13 + JDK 17, compile/target SDK 36.
// Upgrading to AGP 9.x (built-in Kotlin) is a separate, deliberate
// migration for Akun 1/Akun 5, not part of the first successful build.
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.10" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}
