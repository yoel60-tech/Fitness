import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
}

/** One value out of version.properties at the repository root. */
fun appVersion(key: String): String {
    val props = Properties().apply {
        rootProject.file("version.properties").inputStream().use { load(it) }
    }
    return requireNotNull(props.getProperty(key)) { "$key missing from version.properties" }
}

android {
    namespace = "com.fitness.app"
    // 36, not 35: the real Health Connect permission flow on Android 16
    // devices requires an app compiled against API 36 — a beta client
    // library targeting 35 gets routed to the wrong system permission
    // activity and the request silently no-ops.
    compileSdk = 36

    defaultConfig {
        applicationId = "com.fitness.app"
        minSdk = 26
        targetSdk = 36
        // Read from version.properties, which scripts/release.sh bumps, so
        // every distributed build is distinguishable on the phone.
        versionCode = appVersion("versionCode").toInt()
        versionName = appVersion("versionName")
    }

    // Fixed debug key (public, password "android") so every CI build is signed the same
    // way and a new APK installs over the previous one.
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "11"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(project(":core"))
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    // Google Sign-In via Credential Manager
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)

    // Barcode: generate with ZXing, scan with the Play Services code scanner
    // (no camera permission or CameraX plumbing needed).
    implementation(libs.zxing.core)
    implementation(libs.play.services.code.scanner)
    implementation(libs.androidx.print)

    // Calories burned / steps, display-only. Phone-only — Wear has its own
    // Health Services API, out of scope here, so this stays out of :core.
    implementation(libs.health.connect.client)

    // The weekly measurement reminder. WorkManager rather than AlarmManager
    // because it re-arms itself after a reboot without this app declaring
    // RECEIVE_BOOT_COMPLETED, and because an exact alarm would need
    // SCHEDULE_EXACT_ALARM — a policy-sensitive permission a Friday-morning
    // nudge does not come close to justifying. :app only; :core has no
    // notifications to post.
    implementation(libs.androidx.work.runtime)
}
