// SPDX-License-Identifier: MPL-2.0
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
}

fun readUpstreamEnv(): Map<String, String> {
    val envFile = rootProject.file("upstream.env")
    if (!envFile.exists()) return emptyMap()
    return envFile.readLines(Charsets.UTF_8)
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("=") }
        .associate { line ->
            val idx = line.indexOf('=')
            line.substring(0, idx).trim() to line.substring(idx + 1).trim()
        }
}

fun escapeBuildConfigString(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

val upstreamEnv = readUpstreamEnv()
val esrCommit = upstreamEnv["ESR_COMMIT"].orEmpty().ifBlank { "unknown" }
val esrTag = upstreamEnv["ESR_TAG"].orEmpty().ifBlank { "unknown" }
val targetAbi = (findProperty("corsacTargetAbi") as? String)?.takeIf { it.isNotBlank() }
    ?: upstreamEnv["TARGET_ABI"].orEmpty().ifBlank { "armeabi-v7a" }
require(targetAbi == "armeabi-v7a" || targetAbi == "arm64-v8a") {
    "Unsupported corsacTargetAbi '$targetAbi' (expected armeabi-v7a or arm64-v8a)"
}
val geckoViewAarName = if (targetAbi == "arm64-v8a") {
    upstreamEnv["GECKOVIEW_AAR_NAME_ARM64"].orEmpty().ifBlank { "geckoview-corsac-arm64.aar" }
} else {
    upstreamEnv["GECKOVIEW_AAR_NAME"].orEmpty().ifBlank { "geckoview-corsac-armv7.aar" }
}
val generatedNoticesDir = layout.buildDirectory.dir("generated/assets/thirdPartyNotices")

val releaseKeystorePath = System.getenv("CORSAC_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val releaseKeystorePassword = System.getenv("CORSAC_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val releaseKeyAlias = System.getenv("CORSAC_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val releaseKeyPassword = System.getenv("CORSAC_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val hasReleaseSigning = releaseKeystorePath != null &&
    releaseKeystorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

val syncThirdPartyNotices = tasks.register<Copy>("syncThirdPartyNotices") {
    from(rootProject.file("docs/THIRD_PARTY_NOTICES.md"))
    into(generatedNoticesDir)
}

android {
    namespace = "io.github.word_sys.corsac"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.word_sys.corsac"
        minSdk = 23
        targetSdk = 35
        versionCode = 9
        versionName = "0.6.0-esr153"

        buildConfigField("String", "ESR_COMMIT", "\"${escapeBuildConfigString(esrCommit)}\"")
        buildConfigField("String", "ESR_TAG", "\"${escapeBuildConfigString(esrTag)}\"")
        buildConfigField("String", "TARGET_ABI", "\"${escapeBuildConfigString(targetAbi)}\"")

        ndk {
            abiFilters += targetAbi
        }

        resourceConfigurations += listOf("en")

        vectorDrawables.useSupportLibrary = true
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = rootProject.file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
            enableV1Signing = true
            enableV2Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo {
                include = false
            }
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("releaseDebuggable") {
            initWith(getByName("release"))
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release", "debug")
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = false
    }

    androidResources {
        // Keep GeckoView omni.ja uncompressed so the engine can mmap it directly.
        noCompress += "ja"
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    experimentalProperties["android.experimental.r8.dex-startup-optimization"] = true
    experimentalProperties["android.experimental.art-profile-r8-rewriting"] = true

    packaging {
        resources {
            excludes += listOf(
                "META-INF/*.kotlin_module",
                "META-INF/*.version",
                "META-INF/com/android/build/gradle/app-metadata.properties",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/**/LICENSE*",
                "META-INF/**/NOTICE*",
                "kotlin/**",
                "kotlin-tooling-metadata.json",
                "DebugProbesKt.bin",
            )
        }
        jniLibs {
            // v0.2.1: compress .so inside APK (~45-50% smaller downloads per ABI) while keeping ELF64 16 KB alignment.
            useLegacyPackaging = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    sourceSets.getByName("main").assets.srcDir(generatedNoticesDir)
    sourceSets.getByName("releaseDebuggable").java.srcDir("src/release/java")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

tasks.named("preBuild") {
    dependsOn(syncThirdPartyNotices)
}

tasks.matching {
    it.name.startsWith("merge") && it.name.endsWith("Assets") ||
        it.name.startsWith("generate") && it.name.endsWith("Assets") ||
        it.name.startsWith("package") && it.name.contains("UnitTest")
}.configureEach {
    dependsOn(syncThirdPartyNotices)
}

dependencies {
    implementation(files("libs/$geckoViewAarName"))
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.coordinatorlayout)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.preference.ktx)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.material)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.lifecycle:lifecycle-process:${libs.versions.lifecycleRuntimeKtx.get()}")
    // Required at runtime by GeckoView DebugConfig because the local AAR lacks POM metadata.
    implementation("org.yaml:snakeyaml:2.2")
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
