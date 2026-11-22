plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.ilauncher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.ilauncher"
        minSdk = 29
        targetSdk = 35
        versionCode = 121
        versionName = "0.29.2"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// No third-party dependencies on purpose: the app is framework +
// kotlin-stdlib only, which keeps the Termux Gradle build light.
dependencies {
}
