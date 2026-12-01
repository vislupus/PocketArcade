// Pinned toolchain (owner's known-good profile): Gradle 8.11.1, AGP 8.7.3, Kotlin 2.1.20.
// Do not use dynamic versions. Upgrade deliberately and re-test the release build.
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
}
