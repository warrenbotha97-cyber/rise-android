plugins {
    id("com.android.application")
}

android {
    namespace = "app.rise.wear.facefitness"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.rise.wear.face.fitness"
        minSdk = 33
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
}
