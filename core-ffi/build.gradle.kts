// SPDX-License-Identifier: GPL-3.0-or-later

import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
}

// `ishell.core.dir` in local.properties overrides where the Rust core lives,
// for development against a separate ../ishell-core checkout instead of the
// third_party/ishell-core submodule pinned here. See README.md.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val coreDir: File = localProperties.getProperty("ishell.core.dir")
    ?.let { file(it) }
    ?: rootProject.file("third_party/ishell-core")

val rustJniLibsDir = layout.buildDirectory.dir("rustJniLibs")
val uniffiGeneratedDir = layout.buildDirectory.dir("generated/uniffi")

val ndkVersionString: String = libs.versions.ndk.get()

val sdkDir: File = localProperties.getProperty("sdk.dir")
    ?.let { file(it) }
    ?: rootProject.file(System.getenv("ANDROID_HOME") ?: error("sdk.dir not set in local.properties"))

val androidNdkHome: File = file("$sdkDir/ndk/$ndkVersionString")

// What makes the same commit give the same .so on any machine (docs/release.md): no
// path of this one, which panic messages would carry, and the core's commit date as
// the only clock a build script may read.
val cargoHome: String = System.getenv("CARGO_HOME") ?: "${System.getProperty("user.home")}/.cargo"
val reproducibleRustFlags: String = listOf(
    "--remap-path-prefix=$cargoHome=/cargo",
    "--remap-path-prefix=${coreDir.absolutePath}=/ishell-core",
).joinToString("\u001f") // CARGO_ENCODED_RUSTFLAGS' separator: a path may have spaces.

val coreCommitTime: Provider<String> = providers.exec {
    commandLine("git", "-C", coreDir.absolutePath, "log", "-1", "--format=%ct")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().ifEmpty { "0" } }

// Inputs shared by every Rust task below: anything that can change what gets
// built, so Gradle's up-to-date check doesn't skip a real rebuild and doesn't
// re-run cargo (which has its own, slower up-to-date check) when nothing
// relevant changed.
fun Task.rustSourceInputs() {
    inputs.files(
        fileTree(coreDir) {
            include(
                "Cargo.toml",
                "Cargo.lock",
                "rust-toolchain.toml",
                "audiohash/Cargo.toml",
                "audiohash/src/**",
                "core/Cargo.toml",
                "core/src/**",
                "core/build.rs",
                "core-ffi/Cargo.toml",
                "core-ffi/src/**",
                "uniffi-bindgen/Cargo.toml",
                "uniffi-bindgen/src/**",
            )
        },
    ).withPropertyName("rustSources")
}

val buildRustCoreHostLib = tasks.register<Exec>("buildRustCoreHostLib") {
    description = "Builds the host (unstripped) cdylib that uniffi-bindgen reads its metadata from."
    rustSourceInputs()
    val hostLib = file("$coreDir/target/debug/libishell_core_ffi.so")
    outputs.file(hostLib).withPropertyName("hostLib")
    workingDir = coreDir
    commandLine("cargo", "build", "-p", "ishell-core-ffi")
}

val buildUniffiBindgenTool = tasks.register<Exec>("buildUniffiBindgenTool") {
    description = "Builds the core's own uniffi-bindgen binary used to generate the Kotlin bindings."
    rustSourceInputs()
    val bindgenBin = file("$coreDir/target/debug/uniffi-bindgen")
    outputs.file(bindgenBin).withPropertyName("bindgenBin")
    workingDir = coreDir
    commandLine("cargo", "build", "-p", "uniffi-bindgen")
}

val generateUniffiBindings = tasks.register<UniffiBindgenTask>("generateUniffiBindings") {
    description = "Generates the Kotlin uniffi bindings from the unstripped host cdylib."
    dependsOn(buildRustCoreHostLib, buildUniffiBindgenTool)
    inputs.file(buildRustCoreHostLib.get().outputs.files.singleFile).withPropertyName("hostLib")
    generatedDir.set(uniffiGeneratedDir)
    workingDir = coreDir
    doFirst {
        generatedDir.get().asFile.let { dir ->
            dir.deleteRecursively()
            dir.mkdirs()
        }
    }
    commandLine(
        buildUniffiBindgenTool.get().outputs.files.singleFile.absolutePath,
        "generate",
        "--library",
        buildRustCoreHostLib.get().outputs.files.singleFile.absolutePath,
        "--language",
        "kotlin",
        "--out-dir",
        generatedDir.get().asFile.absolutePath,
        "--no-format",
    )
}

// Plain Exec tasks can't be wired as a variant's generated source directory
// (AGP 9 rejects Provider-based SourceSet.srcDir() and requires the Variant
// API's addGeneratedSourceDirectory(task) { task.someDirectoryProperty }
// instead, which needs the directory to be a declared DirectoryProperty on
// the task itself).
abstract class RustNdkBuildTask : Exec() {
    @get:OutputDirectory
    abstract val jniLibsDir: DirectoryProperty
}

abstract class UniffiBindgenTask : Exec() {
    @get:OutputDirectory
    abstract val generatedDir: DirectoryProperty
}

val buildRustCoreAndroid = tasks.register<RustNdkBuildTask>("buildRustCoreAndroid") {
    description = "Cross-compiles the Rust core for Android (arm64-v8a, x86_64) via cargo-ndk."
    rustSourceInputs()
    jniLibsDir.set(rustJniLibsDir)
    workingDir = coreDir
    doFirst {
        environment("ANDROID_NDK_HOME", androidNdkHome.absolutePath)
        environment("CARGO_ENCODED_RUSTFLAGS", reproducibleRustFlags)
        environment("SOURCE_DATE_EPOCH", coreCommitTime.get())
        jniLibsDir.get().asFile.let { dir ->
            dir.deleteRecursively()
            dir.mkdirs()
        }
    }
    commandLine(
        "cargo",
        "ndk",
        "-t",
        "arm64-v8a",
        "-t",
        "x86_64",
        "-P",
        android.defaultConfig.minSdk.toString(),
        "-o",
        jniLibsDir.get().asFile.absolutePath,
        "--",
        "build",
        "--release",
        "-p",
        "ishell-core-ffi",
    )
}

android {
    namespace = "com.ishell.coreffi"
    ndkVersion = ndkVersionString

    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("proguard-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// AGP 9 rejects Provider-based AndroidSourceSet.srcDir() for generated
// directories; the Variant API below both registers the directory and
// carries the task dependency (merge*JniLibFolders / compile*Kotlin pick
// these up without any extra dependsOn wiring).
androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(buildRustCoreAndroid) { it.jniLibsDir }
        variant.sources.kotlin?.addGeneratedSourceDirectory(generateUniffiBindings) { it.generatedDir }
    }
}

dependencies {
    implementation(variantOf(libs.jna) { artifactType("aar") })
    implementation(libs.kotlinx.coroutines.core)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
