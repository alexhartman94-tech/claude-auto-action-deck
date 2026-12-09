plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.claudeauto.actiondeck"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.claudeauto.actiondeck"
        minSdk = 29
        targetSdk = 36
        // Play needs a higher versionCode on every upload: use the CI run number.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 4
        versionName = "0.3.0"
    }

    // Optional release signing from environment variables (used by the GitHub build).
    // Without them, the debug build is signed with the local debug key.
    val ksPath = System.getenv("CA_KEYSTORE_PATH")
    signingConfigs {
        if (ksPath != null) {
            create("personal") {
                storeFile = file(ksPath)
                storePassword = System.getenv("CA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CA_KEY_ALIAS")
                keyPassword = System.getenv("CA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (ksPath != null) signingConfig = signingConfigs.getByName("personal")
        }
        getByName("release") {
            isMinifyEnabled = false
            if (ksPath != null) signingConfig = signingConfigs.getByName("personal")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Kotlin 2.2 (the media and car libraries are built with it): compilerOptions replaces kotlinOptions.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // 1.8.0-rc01: first release with the media category + player screen (1.8 final not out yet, Dec 8).
    implementation("androidx.car.app:app:1.8.0-rc01")
    implementation("androidx.car.app:app-projected:1.8.0-rc01")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-common:2.8.7")
    implementation("androidx.annotation:annotation:1.9.1")

    testImplementation("junit:junit:4.13.2")
}
