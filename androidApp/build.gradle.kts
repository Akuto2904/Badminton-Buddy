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

android {
    // The Kotlin package and namespace stay com.example.badmintonbuddy; only the Play application ID
    // (permanent once published) differs. Everything else derives it from ${applicationId} or packageName.
    namespace = "com.example.badmintonbuddy"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "app.badmintonbuddy.android"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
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
    buildTypes {
        release {
            isMinifyEnabled = false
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