plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI passes the GitHub run number, so every build has a higher version code (required by Google Play).
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

// Upload key for Google Play, provided by CI from repository secrets (see README). When it is present,
// both the APK and the bundle are signed with it, so every build has the same, stable signature.
val playKeystore = System.getenv("PLAY_UPLOAD_KEYSTORE_FILE")
val usePlaySigning = playKeystore != null && file(playKeystore).exists()

android {
    namespace = "cz.keslicer"
    compileSdk = 36

    defaultConfig {
        applicationId = "cz.keslicer"
        minSdk = 28
        targetSdk = 36
        versionCode = 100 + buildNumber
        versionName = "0.2.$buildNumber"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        if (usePlaySigning) {
            create("play") {
                storeFile = file(playKeystore!!)
                storePassword = System.getenv("PLAY_UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PLAY_UPLOAD_KEY_ALIAS") ?: "upload"
                keyPassword = System.getenv("PLAY_UPLOAD_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Upload key from repository secrets; without it the (per-machine) debug key.
            signingConfig = if (usePlaySigning) signingConfigs.getByName("play") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging {
        jniLibs { useLegacyPackaging = false }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
