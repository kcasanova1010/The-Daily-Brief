plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.morningbrief.middletown"
    compileSdk = 34

    signingConfigs {
        // Fixed signing key so every build installs OVER the previous one.
        // The keystore file (app/debug.keystore) is committed to the repo on
        // purpose: it is a throwaway debug key for a personal sideloaded app,
        // and a stable signature matters more than its secrecy here.
        create("stableDebug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            storeType = "PKCS12"
        }
    }

    defaultConfig {
        applicationId = "com.morningbrief.middletown"
        minSdk = 26
        targetSdk = 34
        versionCode = 12
        versionName = "2.4.6"
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("stableDebug")
        }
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

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
}
