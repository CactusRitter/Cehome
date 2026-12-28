import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.cehome.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cehome.app"
        // 29, not the family's 26: the Google Home APIs need Android 10.
        minSdk = 29
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 38
        versionName = "3.13.1"
        // Spotify: the app's Client ID (not secret: Spotify uses PKCE). It lives in local.properties like Cemail's ids.
        val localProps = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"${localProps.getProperty("cehome.spotify.clientId", "")}\"")
        // AppAuth brings Spotify's answer back to Cehome through this scheme (com.cehome.app://spotify).
        // The Philips Hue cloud: its app's id, and our own server (Ce/sync-worker), which keeps the secret.
        buildConfigField("String", "HUE_CLIENT_ID", "\"${localProps.getProperty("cehome.hue.clientId", "")}\"")
        buildConfigField("String", "SYNC_URL", "\"${localProps.getProperty("SYNC_URL", "https://localhost")}\"")
        buildConfigField("String", "SYNC_APP_KEY", "\"${localProps.getProperty("SYNC_APP_KEY", "")}\"")
        manifestPlaceholders["appAuthRedirectScheme"] = "com.cehome.app"
        manifestPlaceholders["appLabel"] = "Cehome"
    }

    // Firma propia: keystore/keystore.properties (fuera de git; copia en Drive: Ce Apps/Común).
    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore/keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        // Debug is signed with the release key too: Google's OAuth client is tied to that key's SHA-1.
        debug {
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions { unitTests.isIncludeAndroidResources = true }

    androidResources {
        generateLocaleConfig = true
    }
}

dependencies {
    implementation(project(":kit"))
    implementation(project(":kitauth"))
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.glance.appwidget)
    implementation(libs.play.services.location)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    // The barcode of a film's box: Google Play services' own scanner, so Cehome needs no camera permission.
    implementation(libs.play.services.code.scanner)
    // The words on a cover, when nobody knows its barcode (read on the phone itself).
    implementation(libs.mlkit.text.recognition)
    implementation(libs.play.services.home)
    implementation(libs.play.services.home.types)
    // The Home SDK is built against coroutines 1.11: older ones crash it (NoSuchMethodError Mutex.unlock).
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.okhttp.tls)
    debugImplementation(libs.androidx.ui.tooling)
}
