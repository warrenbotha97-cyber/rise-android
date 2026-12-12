plugins {
    id("com.android.application")
}

android {
    namespace = "app.rise.wear.facefitness"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.rise.wear.face.fitness"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
    signingConfigs {
        create("upload") {
            val ks = System.getenv("RISE_KEYSTORE_FILE")
            if (!ks.isNullOrEmpty()) {
                storeFile = file(ks)
                storePassword = System.getenv("RISE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RISE_KEY_ALIAS")
                keyPassword = System.getenv("RISE_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (!System.getenv("RISE_KEYSTORE_FILE").isNullOrEmpty()) signingConfig = signingConfigs.getByName("upload")
        }
    }
}
