import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firebase config is read from local.properties (git-ignored), never committed.
// Keys: firebase.projectId, firebase.appId, firebase.apiKey, firebase.cloudModel
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun prop(key: String, default: String = "") = "\"" + (localProps.getProperty(key) ?: default) + "\""

android {
    namespace = "com.ajstudio.pomodecklauncher"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ajstudio.pomodecklauncher"
        minSdk = 26
        targetSdk = 36
        versionCode = 20
        versionName = "2.1-kiroween"
        // Off unless built with -PaiDiag=true: lets a signed release build log the AI lane trace (tag PomoAi). Never on by default.
        buildConfigField("boolean", "AI_DIAG", project.hasProperty("aiDiag").toString())
        buildConfigField("String", "FB_PROJECT_ID", prop("firebase.projectId"))
        buildConfigField("String", "FB_APP_ID", prop("firebase.appId"))
        buildConfigField("String", "FB_API_KEY", prop("firebase.apiKey"))
        buildConfigField("String", "LIVE_MODEL", prop("firebase.liveModel", "gemini-2.5-flash-native-audio-preview-12-2025"))
        buildConfigField("String", "CLOUD_MODEL", prop("firebase.cloudModel", "gemini-3.5-flash-lite"))
        // Tried in order when the main model is over quota. Remote Config cloud_fallback_models overrides this.
        buildConfigField("String", "CLOUD_FALLBACKS", prop("firebase.cloudFallbacks", "gemini-3.5-flash,gemini-4-neon,gemini-4-carbon,gemini-4-hydrogen,gemini-4-argon"))
    }

    // Release signing values come from local.properties only (git-ignored). Without them the
    // release build is simply unsigned.
    signingConfigs {
        create("release") {
            val store = localProps.getProperty("release.storeFile")
            if (store != null) {
                storeFile = file(store)
                storePassword = localProps.getProperty("release.storePassword")
                keyAlias = localProps.getProperty("release.keyAlias")
                keyPassword = localProps.getProperty("release.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // -PsignWithDebug=true signs the same minified build with the debug key, only to test R8 output
            // on a phone that has the debug build installed (a different key cannot update it).
            if (project.hasProperty("signWithDebug")) signingConfig = signingConfigs.getByName("debug")
            else if (localProps.getProperty("release.storeFile") != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        jvmToolchain(17)
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")

    val composeBom = platform("androidx.compose:compose-bom:2025.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Firebase AI Logic hybrid inference (versions from the Android hybrid get-started guide).
    // The on-device SDK is not in the Firebase BoM yet.
    implementation("com.google.firebase:firebase-ai:18.2.0")
    implementation("com.google.firebase:firebase-ai-ondevice:16.0.0-beta08")
    implementation("com.google.firebase:firebase-appcheck-debug:20.1.0")
    // Remote Config for routing values. 24.0.1 depends on firebase-common 23.0.0, the version already resolved here.
    implementation("com.google.firebase:firebase-config:24.0.1")
    // FunctionCallPart.args is a map of JsonElement, so the compiler needs this on the classpath.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    // Pomo's face (the Rive mascot file is res/raw/pomo.riv).
    implementation("app.rive:rive-android:11.17.0")

    // Background agent runs (local only).
    implementation("androidx.work:work-runtime-ktx:2.10.1")

    testImplementation("junit:junit:4.13.2")
    // A real SQLite on the desktop JVM, so the notification table migration and its caps are tested on real SQL.
    testImplementation("org.xerial:sqlite-jdbc:3.46.1.3")
    // android.jar only has stubs for org.json, so JVM tests bring the real classes.
    testImplementation("org.json:json:20180813")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
