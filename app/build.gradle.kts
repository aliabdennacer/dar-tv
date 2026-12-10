plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val keystorePath: String? = System.getenv("DAR_KEYSTORE_PATH")

android {
    namespace = "com.ali.dar"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ali.dar"
        minSdk = 26
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    signingConfigs {
        create("dar") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("DAR_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DAR_KEY_ALIAS")
                keyPassword = System.getenv("DAR_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keystorePath != null) signingConfigs.getByName("dar") else signingConfigs.getByName("debug")
        }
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

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}
