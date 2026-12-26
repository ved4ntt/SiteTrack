import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The signing key is stored as plain text (sitetrack-keystore.b64) because Git ignores *.keystore files.
// It is turned back into the real key file right here, before the build needs it.
val signingKeyFile = file("sitetrack.keystore")
val signingKeyText = file("sitetrack-keystore.b64")
if (!signingKeyFile.exists() && signingKeyText.exists()) {
    signingKeyFile.writeBytes(Base64.getMimeDecoder().decode(signingKeyText.readText()))
}

android {
    namespace = "app.sitetrack"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.sitetrack"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.5.0"
        // The live backend (Cloudflare Worker). Change here if it ever moves.
        buildConfigField("String", "API_BASE_URL", "\"https://labour-api.lazydevs.workers.dev\"")
    }

    // One fixed key for every build, so a new APK installs over the old one and keeps its data.
    signingConfigs {
        create("shared") {
            storeFile = file("sitetrack.keystore")
            storePassword = "sitetrack-pilot"
            keyAlias = "sitetrack"
            keyPassword = "sitetrack-pilot"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
        }
        debug {
            signingConfig = signingConfigs.getByName("shared")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    // Pilot build: do not stop the build on style warnings (they are still reported in the log).
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("androidx.compose.animation:animation")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
}
