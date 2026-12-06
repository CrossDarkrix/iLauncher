import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing is used only when keystore.properties exists in the
// project root (it is not part of the published source tree). Without
// it, release builds fall back to the debug key.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties()
if (keystorePropsFile.exists()) {
    keystorePropsFile.inputStream().use { keystoreProps.load(it) }
}

android {
    namespace = "com.crossdarkrix.ioshome"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.crossdarkrix.ilauncher"
        minSdk = 29
        targetSdk = 35
        versionCode = 212
        versionName = "0.45.12"
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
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

// Almost no third-party dependencies: the app is framework +
// kotlin-stdlib only, which keeps the Termux Gradle build light.
// The single exception is BouncyCastle, used by the built-in
// AirPlay Cast (pairing cryptography) in the cast package.
dependencies {
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
}
