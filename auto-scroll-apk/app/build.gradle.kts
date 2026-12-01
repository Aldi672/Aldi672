plugins {
    id("com.android.application")
}

android {
    namespace = "id.autoscroll.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "id.autoscroll.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

dependencies {
    // Tidak ada dependensi eksternal: hanya framework Android + OpenCV.
    // Sumber Java OpenCV disalin ke app/src/main/java saat build (lihat
    // workflow build-apk.yml dan tools/build-local.sh).
}
