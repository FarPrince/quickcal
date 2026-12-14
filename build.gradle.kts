// The same toolchain as PCRM and Budget: AGP 9 (with Kotlin built in), Kotlin 2.4's Compose compiler.
plugins {
    id("com.android.application") version "9.5.1" apply false
    id("com.android.library") version "9.5.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
