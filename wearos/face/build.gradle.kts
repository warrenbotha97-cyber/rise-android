plugins {
    id("com.android.application")
}

android {
    namespace = "app.rise.wear.face"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.rise.wear.face.digital"
        minSdk = 33
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
}
