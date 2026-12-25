import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 发布签名配置位于 keystore/signing.properties（不提交到版本库）。
val signingPropertiesFile = rootProject.file("keystore/signing.properties")
val signingProperties = Properties().apply {
    if (signingPropertiesFile.exists()) {
        signingPropertiesFile.inputStream().use { load(it) }
    }
}

// 版本名：主版本.年份.月日，例如 1.26.1225 = 1.x，2026 年 12 月 25 日。
val appVersionName = "1.26.1226"

/**
 * 版本号由版本名自动派生：major * 1_000_000 + YY * 10_000 + MMDD。
 * 例：1.26.1225 -> 1_261_225。保证同主版本下随时间单调递增。
 */
fun versionCodeFromName(name: String): Int {
    val parts = name.split(".")
    require(parts.size == 3) { "版本名必须为 主版本.年份.月日 格式：$name" }
    val major = parts[0].toIntOrNull() ?: error("版本名主版本段无效：$name")
    val year = parts[1].toIntOrNull() ?: error("版本名年份段无效：$name")
    val monthDay = parts[2].toIntOrNull() ?: error("版本名月日段无效：$name")
    require(major >= 0) { "主版本必须 ≥ 0：$name" }
    require(parts[1].length == 2) { "年份段必须为两位：$name" }
    require(parts[2].length == 4) { "月日段必须为四位 MMDD：$name" }
    val month = monthDay / 100
    val day = monthDay % 100
    require(month in 1..12) { "版本名月份无效（01–12）：$name" }
    require(day in 1..31) { "版本名日期无效（01–31）：$name" }
    return major * 1_000_000 + year * 10_000 + monthDay
}

android {
    namespace = "org.xzhi.databridge"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }

    defaultConfig {
        applicationId = "org.xzhi.databridge"
        minSdk = 29
        targetSdk = 37
        versionCode = versionCodeFromName(appVersionName)
        versionName = appVersionName
        vectorDrawables { useSupportLibrary = false }
        // 本地 HTTP 服务只提供 arm64 二进制，APK 也只保留 arm64-v8a。
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        if (signingPropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(signingProperties.getProperty("storeFile"))
                storePassword = signingProperties.getProperty("storePassword")
                keyAlias = signingProperties.getProperty("keyAlias")
                keyPassword = signingProperties.getProperty("keyPassword")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (signingPropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // 让原生库（含 Go 的 libdatabridge_http.so）解压到 nativeLibraryDir，才能被 su 执行。
        jniLibs {
            useLegacyPackaging = true
            // Go 二进制已经 -s -w 过，不需要 Android 的 strip 再处理。
            keepDebugSymbols += "**/libdatabridge_http.so"
        }
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-icons-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-squircle-android:0.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // libsu：执行 root 命令（维护固定版本，见 settings.gradle.kts 的 jitpack 仓库）
    implementation("com.github.topjohnwu.libsu:core:6.0.0")
    testImplementation("junit:junit:4.13.2")
}