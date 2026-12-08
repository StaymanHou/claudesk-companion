plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.claudesk.companion.probe"
    // Compose BOM 2026.12 needs compileSdk 37.1+ (AAR metadata check).
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        // Never the product's id (com.claudesk.companion): the harness must not collide with it.
        applicationId = "com.claudesk.companion.probe"
        // 28, not the product's 31: the operator's test phone (<oneplus>) runs Android 9.
        // WP4's API 30/31 calls go behind Build.VERSION.SDK_INT checks.
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "0.1-probe"
    }

    // Release signing: the operator's key, which lives OUTSIDE the repo. Its path and passwords
    // come only from ~/.gradle/gradle.properties (never from this repo). The config is always
    // attached to the release build type, so missing properties fail the build loudly
    // (AGP: SigningConfig "release" is missing required property …) instead of quietly
    // producing an unsigned APK.
    signingConfigs {
        create("release") {
            providers.gradleProperty("CLAUDESK_RELEASE_STORE_FILE").orNull?.let { storeFile = file(it) }
            storePassword = providers.gradleProperty("CLAUDESK_RELEASE_STORE_PASSWORD").orNull
            keyAlias = providers.gradleProperty("CLAUDESK_RELEASE_KEY_ALIAS").orNull
            keyPassword = providers.gradleProperty("CLAUDESK_RELEASE_KEY_PASSWORD").orNull
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            // Lets the debug and release harness builds sit side by side on one phone.
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // WP4.3: the dictation prompts live next to the scoring script in probes/wp4/.
    sourceSets {
        getByName("main") {
            assets.directories.add("../../wp4/assets")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
}
