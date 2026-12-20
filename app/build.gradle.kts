import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Cartesia TTS key for the reminder-call voice. Put `CARTESIA_API_KEY=...` in
// local.properties (gitignored) or set it as an env var in CI. Empty by default,
// in which case the call falls back to on-device system TTS.
val cartesiaApiKey: String = run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
    props.getProperty("CARTESIA_API_KEY") ?: System.getenv("CARTESIA_API_KEY") ?: ""
}

// HuggingFace read token. REQUIRED to download the shipped model: AiModel
// .DOWNLOAD_URL points at litert-community/Gemma3-1B-IT, a GATED repo that 401s
// (or 403s, if you haven't accepted the Gemma license) for anonymous requests —
// ModelDownloadWorker sends this as a Bearer header and surfaces those codes.
// Put `HF_TOKEN=hf_...` in local.properties (gitignored) or set it as a CI env
// var. Empty by default, in which case the in-app model download fails.
// Release signing. Private key, never committed: set RELEASE_KEYSTORE_FILE (path to
// a .p12/.jks), RELEASE_KEYSTORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD
// as env vars (CI secrets) or in local.properties. Unset -> release stays unsigned.
fun releaseProp(name: String): String? {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
    return System.getenv(name) ?: props.getProperty(name)
}

val hfToken: String = run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
    props.getProperty("HF_TOKEN") ?: System.getenv("HF_TOKEN") ?: ""
}

android {
    namespace = "com.quiver.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.quiver.app"
        minSdk = 29
        targetSdk = 36
        // CI overrides these per build (via the GitHub Actions run number) so each
        // release has a higher versionCode and installs as an update.
        versionCode = (System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1)
        versionName = System.getenv("VERSION_NAME") ?: "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Real phones are arm64; shipping one ABI of MediaPipe's/ML Kit's native
        // libraries keeps the APK slim.
        ndk { abiFilters += "arm64-v8a" }

        buildConfigField("String", "CARTESIA_API_KEY", "\"$cartesiaApiKey\"")
        buildConfigField("String", "HF_TOKEN", "\"$hfToken\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Two editions from one codebase (see Edition.kt):
    //  - full: every mini-app; installed directly, keeps the existing package.
    //  - play: for Google Play — without Expenses (bank SMS), Focus (accessibility
    //    service) and Screenshots (all-files access), whose permissions Play
    //    restricts. Its manifest leaves those permissions and components out.
    flavorDimensions += "edition"
    productFlavors {
        create("full") {
            dimension = "edition"
        }
        create("play") {
            dimension = "edition"
            applicationIdSuffix = ".play"
        }
    }

    signingConfigs {
        // Fixed, checked-in debug keystore so every build (local and CI) is
        // signed with the SAME key — required for installing updates over a
        // previous version without uninstalling. Debug-only; not sensitive.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        releaseProp("RELEASE_KEYSTORE_FILE")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = releaseProp("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = releaseProp("RELEASE_KEY_ALIAS")
                keyPassword = releaseProp("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
}

// AppFunctions KSP: aggregate this module's @AppFunction declarations into the
// metadata the OS assistant (Gemini) reads.
ksp {
    arg("appfunctions:aggregateAppFunctions", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.work.runtime.ktx)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Lifecycle
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // Jetpack Compose (hub, currency, calendar mini-apps)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    debugImplementation(libs.compose.ui.tooling)

    // Home-screen widgets (agenda / quick actions / month spend)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.health.connect)

    // On-device LLM runtime: runs the Gemma 3 1B .task (MediaPipe LLM Inference).
    implementation(libs.mediapipe.tasks.genai)
    // Gemini Nano (the model already on the phone, via AICore) for the in-app chat on supported phones.
    implementation("com.google.mlkit:genai-prompt:1.0.0")

    // On-device OCR for screenshot search (bundled Latin + Devanagari models)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.devanagari)

    // AppFunctions — expose Quiver actions to the OS assistant (Gemini, SDK 36+).
    // Alpha API, pinned; all usage isolated in the appfunctions/ package.
    implementation(libs.androidx.appfunctions)
    implementation(libs.androidx.appfunctions.service)
    ksp(libs.androidx.appfunctions.compiler)

    // Currency networking
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    // Move tracker: fused location (same engine Strava/Google Fit use) + OpenStreetMap tiles.
    implementation(libs.play.services.location)
    // Play in-app updates: prompt for a newer Play version (Play edition only; no-op when sideloaded)
    implementation("com.google.android.play:app-update:2.1.0")
    implementation(libs.osmdroid)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}