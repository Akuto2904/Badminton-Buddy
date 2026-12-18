import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.activity.compose)
    // Kept explicit so any transitive fragment dependency resolves to 1.3.0+: fragment 1.2.5's
    // startActivityForResult rejects the Activity Result API's request codes ("Can only use lower
    // 16 bits for requestCode"), which once broke video recording.
    implementation(libs.androidx.fragment)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

// APK outputs are named "Badminton Buddy-<buildType>.apk" (e.g. "Badminton Buddy-debug.apk").
base {
    archivesName = "Badminton Buddy"
}

val youtubeApiKey =providers.gradleProperty("YOUTUBE_API_KEY").orElse("").get()

// Release signing: the upload key comes from keystore.properties in the project root (git-ignored),
// or from the BB_KEYSTORE_FILE / BB_KEYSTORE_PASSWORD / BB_KEY_ALIAS / BB_KEY_PASSWORD environment
// variables (for CI). With neither, release builds are signed with the debug key so they can still be
// installed and tested locally; Play rejects debug-signed uploads, so such a build can't be published.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
fun signingValue(property: String, env: String): String? =
    keystoreProperties.getProperty(property)?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(env).orNull?.takeIf { it.isNotBlank() }
val releaseStoreFile = signingValue("storeFile", "BB_KEYSTORE_FILE")
val releaseSigningConfigured = releaseStoreFile != null

android {
    // The Kotlin package and namespace stay com.example.badmintonbuddy; only the Play application ID
    // (permanent once published) differs. Everything else derives it from ${applicationId} or packageName.
    namespace = "com.example.badmintonbuddy"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "app.badmintonbuddy.android"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // versionCode must go up by at least 1 for every upload to Play (any track) and can never be
        // reused. versionName is what users see (major.minor.patch).
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField(
            "String",
            "YOUTUBE_API_KEY",
            "\"" + youtubeApiKey + "\""
        )
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = signingValue("storePassword", "BB_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "BB_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "BB_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            signingConfig = if (releaseSigningConfigured) {
                signingConfigs.getByName("release")
            } else {
                logger.warn("keystore.properties not found: release builds are signed with the DEBUG key (not uploadable to Play).")
                signingConfigs.getByName("debug")
            }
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
    buildFeatures {
        compose = true
        buildConfig = true
    }
}