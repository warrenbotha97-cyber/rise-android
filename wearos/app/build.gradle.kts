plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.rise.wear"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.rise.dailypeak"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "0.6.0"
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
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.wear.compose:compose-material:1.4.0")
    implementation("androidx.wear.compose:compose-foundation:1.4.0")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.2.1")
}
