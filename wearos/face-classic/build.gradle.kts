plugins {
    id("com.android.application")
}

android {
    namespace = "app.rise.wear.faceclassic"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.rise.wear.face.classic"
        minSdk = 33
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
}
