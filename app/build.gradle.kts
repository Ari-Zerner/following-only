plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.arizerner.followingonly"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.arizerner.followingonly"
        minSdk = 33
        targetSdk = 35
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "0.1"
    }
    buildTypes { release { isMinifyEnabled = false; signingConfig = null } }   // the box signs releases; the key never leaves it
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { testImplementation("junit:junit:4.13.2") }
