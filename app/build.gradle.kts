plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.flori.lockshuffle"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.flori.lockshuffle"
        minSdk = 29
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
    }

    signingConfigs {
        // A fixed key kept in the repo so every build from GitHub installs over the previous one.
        create("shared") {
            storeFile = file("signing.keystore")
            storePassword = "android"
            keyAlias = "lockshuffle"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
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

// No extra libraries needed: the app uses only built-in Android APIs.
