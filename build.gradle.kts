/**
 * Root build script: plugin versions only.
 * The app module applies them; see app/build.gradle.kts.
 */
plugins {
    id("com.android.application") version "9.2.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
    id("com.squareup.wire") version "6.4.7" apply false
}
