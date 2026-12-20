// SPDX-License-Identifier: GPL-3.0-or-later

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Short hash of the ishell-core checkout this APK links against, for mode C's `[sobre]`
// line. Same resolution as core-ffi/build.gradle.kts: `ishell.core.dir` in
// local.properties, else the pinned third_party/ishell-core submodule. Cut here and not
// with `--short`, which prints more digits in a clone where 7 of them are ambiguous.
val coreDirForVersion: File = Properties()
    .apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
    .getProperty("ishell.core.dir")
    ?.let { file(it) }
    ?: rootProject.file("third_party/ishell-core")

val coreCommit: String = runCatching {
    providers.exec {
        commandLine("git", "-C", coreDirForVersion.absolutePath, "rev-parse", "HEAD")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().take(7)
}.getOrNull()?.takeIf { it.isNotEmpty() } ?: "unknown"

// The release key is only ever named by the environment (docs/release.md). Without these
// variables the release APK comes out unsigned, which is how F-Droid builds it.
val releaseSigning: Map<String, String> =
    listOf("ISHELL_KEYSTORE", "ISHELL_KEYSTORE_PASSWORD", "ISHELL_KEY_ALIAS", "ISHELL_KEY_PASSWORD")
        .associateWith { providers.environmentVariable(it).orNull.orEmpty() }
val signRelease = releaseSigning.values.all { it.isNotEmpty() }
check(signRelease || releaseSigning.values.all { it.isEmpty() }) {
    "To sign the release, also set ${releaseSigning.filterValues { it.isEmpty() }.keys.joinToString()}"
}

android {
    namespace = "com.ishell.app"
    // AGP 9's block form, needed to pin the 37.2 minor release that Compose
    // 1.13.0 requires (compileSdk = 37 alone resolves to the 37.0 base).
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    // Strips the native libraries of the dependencies: pinned, or the APK depends on the
    // NDKs installed where it is built.
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        applicationId = "com.ishell.app"
        minSdk = 26
        targetSdk = 37
        // MAJOR * 1_000_000 + MINOR * 10_000 + PATCH * 100 + N, where N is the release
        // candidate's number, or 99 in the final version (docs/release.md). Literals:
        // F-Droid reads both from this file.
        versionCode = 1000001
        versionName = "1.0.0-rc1"
        buildConfigField("String", "CORE_COMMIT", "\"$coreCommit\"")
    }

    // An encrypted block for Google Play, different in every build: F-Droid refuses it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    signingConfigs {
        if (signRelease) {
            create("release") {
                storeFile = file(releaseSigning.getValue("ISHELL_KEYSTORE"))
                storePassword = releaseSigning.getValue("ISHELL_KEYSTORE_PASSWORD")
                storeType = "pkcs12"
                keyAlias = releaseSigning.getValue("ISHELL_KEY_ALIAS")
                keyPassword = releaseSigning.getValue("ISHELL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // Without a per-build-type `ndk.abiFilters`, JNA's @aar ships
        // libjnidispatch.so for armeabi, armeabi-v7a, mips, mips64 and x86
        // too (none of which docs/android.md asks this app to support), and
        // a single shared defaultConfig filter can't also enforce "x86_64 is
        // debug/emulator-only, never published" — that needs debug and
        // release to end up with different ABI sets.
        debug {
            // Lives next to the release on the same phone, with its own data.
            applicationIdSuffix = ".debug"
            ndk {
                abiFilters += setOf("arm64-v8a", "x86_64")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Keep rules: core-ffi's consumer rules (JNA, uniffi) and Media3's own.
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
            // The commit is in the tag; a source tarball or another clone has no .git to read it from.
            vcsInfo.include = false
            ndk {
                abiFilters += setOf("arm64-v8a")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // REUSE sidecars of the logo files: they sit next to a PNG or TXT in
        // res/ and assets/, where AAPT would otherwise refuse or package them.
        ignoreAssetsPatterns += "!*.license"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core-player"))
    implementation(project(":core-ffi"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
