import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// The API base URL is per-machine, not per-source: the emulator reaches the
// host loopback at 10.0.2.2, a physical device on the same LAN needs the
// host's LAN IP, and Slice 6's cloud deploy needs a public hostname. Baking
// any of those into the source would mean editing tracked files per machine,
// so it comes from local.properties (gitignored) with a fallback for the
// common emulator case. See docs/deploy.md.
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { stream -> load(stream) }
}
val apiBaseUrlRaw: String = localProps.getProperty("hisabkora.apiBaseUrl")
    ?: "http://10.0.2.2:3000/"
// Retrofit requires a trailing slash on its base URL; normalise here so a
// hand-edited local.properties cannot produce a runtime "baseUrl must end
// in /" crash only in the field.
val apiBaseUrl: String = apiBaseUrlRaw.removeSuffix("/").plus("/")
val googleDriveClientId: String = localProps.getProperty("hisabkora.googleDriveClientId") ?: ""
val releaseStoreFile: File? = localProps.getProperty("hisabkora.storeFile")
    ?.takeIf { it.isNotBlank() }
    ?.let { path ->
        val candidate = File(path)
        if (candidate.isAbsolute) candidate else rootProject.file(path)
    }
    ?.takeIf { it.exists() }

android {
    namespace = "com.hisabkora.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hisabkora.app"
        // Android 8.0 — covers >99% of active BD devices
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true

        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "GOOGLE_DRIVE_CLIENT_ID", "\"$googleDriveClientId\"")
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = localProps.getProperty("hisabkora.storePassword") ?: ""
                keyAlias = localProps.getProperty("hisabkora.keyAlias") ?: ""
                keyPassword = localProps.getProperty("hisabkora.keyPassword") ?: ""
            }
        }
    }

    buildTypes {
        debug {
            // No release signing needed for Slice 1.
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
        release {
            // enable R8 in a later slice
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        // Slice 3 reads the API base URL out of BuildConfig. Will stay on
        // for the lifetime of the project — it isn't a feature flag.
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        // Offline release builds do not require downloading lint-gradle artifacts.
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.all {
            it.maxHeapSize = "320m"
            it.forkEvery = 0
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("standard") {
            dimension = "distribution"
        }
        create("sideload") {
            dimension = "distribution"
            applicationIdSuffix = ".sideload"
            versionNameSuffix = "-sideload"
        }
    }
}

dependencies {
    // AndroidX core + lifecycle
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.navigation.compose)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // CameraX — all four are required; missing one fails at runtime only.
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // On-device OCR. Bundled variant: the model ships in the APK so the app
    // does not depend on Google Play Services (docs/PLAN.md). Costs ~10MB.
    implementation(libs.google.mlkit.text.recognition)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Networking (Slice 3)
    implementation(libs.retrofit)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit.kotlinx.serialization.converter)

    // WorkManager (Slice 3)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.ksp.androidx.hilt.work)

    // Secure token storage (Slice 3)
    implementation(libs.androidx.security.crypto)

    // Anchor store (Slice 3) — opaque Instant, not sensitive, plaintext is fine.
    implementation(libs.androidx.datastore.preferences)

    // Unit tests
    testImplementation(libs.junit)
    testImplementation(libs.mockk.jvm)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.arch.core.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.work.testing)


    // Instrumented tests
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.mockk.android)
    // Compose UI testing — the BOM above already pins the version, so
    // these two need no version of their own.
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
