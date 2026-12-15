// A stand-in for X's home screen, used only by the emulator test. Never published.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.twitter.android"
    compileSdk = 35
    defaultConfig { applicationId = "com.twitter.android"; minSdk = 33; targetSdk = 35; versionCode = 1; versionName = "fixture" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
