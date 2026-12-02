plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystorePath = System.getenv("KEYSTORE_PATH")
val hasKeystore = !keystorePath.isNullOrBlank()

android {
    namespace = "com.renren.opencode"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.renren"
        minSdk = 26
        targetSdk = 28
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 102
        versionName = System.getenv("VERSION_NAME") ?: "2.0.2"
    }

    signingConfigs {
        if (hasKeystore) {
            create("renren") {
                storeFile = file(keystorePath!!)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS") ?: "renren"
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (hasKeystore) signingConfig = signingConfigs.getByName("renren")
        }
        release {
            isMinifyEnabled = false
            if (hasKeystore) signingConfig = signingConfigs.getByName("renren")
        }
    }

    androidResources {
        noCompress += "zip"
        noCompress += "sh"
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
