// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.yesd3v.yesify"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.yesd3v.yesify"
        minSdk = 26
        targetSdk = 36
        // Releases are dated, like the desktop app's: v2026.11.27 (a second one that day: 2026.11.27.2).
        // The in-app updater compares versionName with the latest GitHub release's tag.
        versionCode = 2026122401
        versionName = "2026.12.24.2"
        // Yesify is now Yield: where that is found, and its package (a test can point both somewhere else).
        buildConfigField("String", "MOVE_FROM", "\"${System.getenv("MOVE_FROM") ?: "https://api.github.com"}\"")
        buildConfigField("String", "MOVE_TO", "\"${System.getenv("MOVE_TO") ?: "com.yesd3v.yield"}\"")
    }

    // Every build is signed with the Yesify key (outside the repo, see keystore.properties), so a
    // release installs over any build, and the updater's APKs over the installed app.
    val keys = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
    signingConfigs {
        if (keys.isNotEmpty()) create("yesify") {
            storeFile = file(keys.getProperty("storeFile"))
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("yesify")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("yesify")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true // NewPipe Extractor needs java.nio on API < 33
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/*.kotlin_module")
    }

    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    coreLibraryDesugaring(libs.desugar)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.okhttp)
    implementation(libs.coroutines.guava)

    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.okhttp)
    // Pinned to the commit that plays "made for kids" songs (TeamNewPipe/NewPipeExtractor PR #1597) until it's
    // released. Its build lists its time-ago patterns under a coordinate JitPack can't serve; Yesify never
    // parses dates through it (StreamResolver asks only for audio links), so they're left out.
    implementation(libs.newpipe.extractor) { exclude(group = "com.github.EspoTek", module = "timeago-parser") }
    implementation(libs.haze)
    implementation(libs.haze.glass)
    implementation(libs.haze.blur)

    testImplementation(libs.junit)
    testImplementation(libs.json) // org.json is only stubs in local unit tests
}
