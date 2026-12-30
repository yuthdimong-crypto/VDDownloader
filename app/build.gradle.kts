plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// GitHub Actions gives every build a new run number (1, 2, 3, ...).
// That number becomes the build number, so each new build has a new version.
val buildNumber: Int = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.vddownloader"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.vddownloader"
        minSdk = 24
        targetSdk = 34
        versionCode = buildNumber
        versionName = System.getenv("VERSION_NAME") ?: "1.0.$buildNumber"
    }
        signingConfigs {
        getByName("debug") {
            val keyFile = System.getenv("KEYSTORE_FILE")
            if (keyFile != null) {
                storeFile = file(keyFile)
                storeType = "PKCS12"
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "vd"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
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

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    // yt-dlp and Python packaged for Android
    implementation("io.github.junkfood02.youtubedl-android:library:0.17.4")
    // ffmpeg, needed to merge video and audio for 1080p and above
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.17.4")
}
