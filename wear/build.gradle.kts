import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
}

/** One value out of version.properties at the repository root. */
fun appVersion(key: String): String {
    val props = Properties().apply {
        rootProject.file("version.properties").inputStream().use { load(it) }
    }
    return requireNotNull(props.getProperty(key)) { "$key missing from version.properties" }
}

/**
 * Upload key for Google Play, from keystore.properties (never committed) or from
 * UPLOAD_KEYSTORE_* environment variables. Without it the release bundle is left
 * unsigned: the public debug.keystore must never become the upload key.
 */
val uploadKey: Map<String, String>? = run {
    val file = rootProject.file("keystore.properties")
    val props = Properties().apply { if (file.exists()) file.inputStream().use { load(it) } }
    fun value(name: String, env: String) = props.getProperty(name) ?: System.getenv(env)
    val values = mapOf(
        "storeFile" to value("storeFile", "UPLOAD_KEYSTORE_FILE"),
        "storePassword" to value("storePassword", "UPLOAD_KEYSTORE_PASSWORD"),
        "keyAlias" to value("keyAlias", "UPLOAD_KEY_ALIAS"),
        "keyPassword" to value("keyPassword", "UPLOAD_KEY_PASSWORD"),
    )
    if (values.values.any { it.isNullOrBlank() }) {
        null
    } else {
        require(!values.getValue("storeFile")!!.endsWith("debug.keystore")) {
            "debug.keystore is public and must not sign release builds"
        }
        values.mapValues { it.value!! }
    }
}

android {
    namespace = "com.fitness.wear"
    compileSdk = 36

    defaultConfig {
        // -PapplicationId=... builds under another name, e.g. one last update
        // for phones that still run com.fitness.app.
        applicationId = (project.findProperty("applicationId") as String?) ?: appVersion("applicationId")
        minSdk = 30
        targetSdk = 35
        // Same application as the phone, so Play needs a versionCode that never
        // collides with the phone's: the watch lives in its own million.
        versionCode = 1_000_000 + appVersion("versionCode").toInt()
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
        uploadKey?.let { key ->
            create("upload") {
                storeFile = rootProject.file(key.getValue("storeFile"))
                storePassword = key.getValue("storePassword")
                keyAlias = key.getValue("keyAlias")
                keyPassword = key.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("upload")
            isMinifyEnabled = false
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
}

dependencies {
    implementation(project(":core"))
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.wear.compose.material)
    implementation(libs.wear.compose.foundation)

    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.material)
    implementation(libs.wear.watchface.complications.data.source)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.guava)
}
