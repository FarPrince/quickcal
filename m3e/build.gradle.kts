plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.m3e"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(platform("androidx.compose:compose-bom:2026.09.00"))
    // Material 3 1.4 and newer has the Expressive components; 1.5 is what PCRM and Budget were built with.
    api("androidx.compose.material3:material3:1.5.0-rc01")
    api("androidx.compose.material:material-icons-extended:1.7.8")
    api("androidx.activity:activity-compose:1.13.0")
}
