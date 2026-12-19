plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "com.claudesk.companion"
    // Compose BOM 2026.12 needs compileSdk 37.1+ (AAR metadata check; seen in the M1 harness).
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.claudesk.companion"
        minSdk = 31 // operator, WP5 2026-12-09
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    // Release signing: the operator's key lives OUTSIDE the repo. Its path and passwords come only
    // from ~/.gradle/gradle.properties. The config is always attached to the release build type, so
    // missing properties fail the build loudly instead of producing an unsigned or debug-signed APK.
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
            // A separate app on the phone: a debug install never has to replace (or be replaced by)
            // the release one, whose key must never change (an uninstall would wipe its data).
            applicationIdSuffix = ".debug"
        }
        // M5 WP1 (probe only, removed at WP4): the link probe needs INTERNET, which the product (debug and
        // release) may not request until WP4. A third app (`.probe`), so the gate's merged-manifest guard
        // keeps checking an INTERNET-free debug APK, and a probe run never touches the debug or release
        // app's HID service, vault or grants. Sources: app/src/probe/ (with a copy of release's no-op debug extras).
        create("probe") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".probe"
            matchingFallbacks += "debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        // Version-update nags depend on what was published today, not on the code: they would turn the
        // gate red overnight with no change here. Bumping pins is a deliberate act (gradle/libs.versions.toml).
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
    }

    testOptions {
        unitTests.all { it.useJUnitPlatform() }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.biometric.compose)
    // M5 WP4: the Claudesk link's protocol (link/LinkProtocol.kt).
    implementation(libs.kotlinx.serialization.json)
    // M5 WP1: the code scanner in the probe build only, so its merged-manifest additions can be read without
    // touching the debug or release APK (WP5 decides whether the product takes it).
    "probeImplementation"(libs.play.services.code.scanner)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}
