import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Signing key stays outside the repository: provide keystore.properties or CI env vars.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun signingProp(propKey: String, envKey: String): String? =
    keystoreProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

val ksFile = signingProp("storeFile", "ANDROID_KEYSTORE_PATH")
val ksPass = signingProp("storePassword", "ANDROID_KEYSTORE_PASSWORD")
val ksAlias = signingProp("keyAlias", "ANDROID_KEY_ALIAS")
val ksKeyPass = signingProp("keyPassword", "ANDROID_KEY_PASSWORD") ?: ksPass
val hasReleaseSigning = ksFile != null && ksPass != null && ksAlias != null && ksKeyPass != null

val resolvedVersionName: String = providers.gradleProperty("appVersion").orNull?.trim()?.takeIf { it.isNotEmpty() }
    ?: run {
        val mygo = rootProject.file("../../mygo.json")
        if (mygo.exists()) {
            Regex("\"version\"\\s*:\\s*\"([^\"]+)\"").find(mygo.readText())?.groupValues?.get(1) ?: "0.3.23"
        } else {
            "0.3.23"
        }
    }

val resolvedVersionCode: Int = providers.gradleProperty("appVersionCode").orNull?.trim()?.toIntOrNull()
    ?: run {
        val m = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)").find(resolvedVersionName)
        if (m != null) {
            val (maj, min, pat) = m.destructured
            maj.toInt() * 10000 + min.toInt() * 100 + pat.toInt()
        } else {
            100
        }
    }

android {
    namespace = "dev.margbug.myhongguo"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "dev.margbug.myhongguo"
        minSdk = 24
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(ksFile!!)
                storePassword = ksPass
                keyAlias = ksAlias
                keyPassword = ksKeyPass
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ""
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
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
        // Sideloaded APKs extract 16 KB-aligned libhgbridge.so cleanly on Android 7 through 15+
        // while keeping APK size compact.
        jniLibs.useLegacyPackaging = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
    }
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showExceptions = true
        showCauses = true
        showStackTraces = true
    }
}

dependencies {
    val composeBom = "2026.09.00"
    val activity = "1.13.0"
    val lifecycle = "2.10.0"
    val media3 = "1.11.1"

    implementation(platform("androidx.compose:compose-bom:$composeBom"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:$activity")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycle")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycle")
    implementation("androidx.core:core-ktx:1.15.0")

    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation(platform("androidx.compose:compose-bom:$composeBom"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
