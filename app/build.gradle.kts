/**
 * App module build script: Android/Kotlin/Compose setup,
 * ABI splits, release shrinking and the optional signing
 * config (from VELOCE_KEYSTORE / VELOCE_STORE_PASSWORD).
 * Version code/name come from Gradle properties so CI and
 * tools/release.py can stamp a release without editing code.
 */
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.squareup.wire")
}
android {
    namespace = "com.pira.veloce"
    compileSdk = 37
    ndkVersion = "28.2.13676358"
    defaultConfig {
        applicationId = "com.pira.veloce"
        minSdk = 23
        targetSdk = 37
        versionCode = providers.gradleProperty("veloceCode").getOrElse("100").toInt()
        versionName = providers.gradleProperty("veloceVersion").getOrElse("1.0.0")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    val signingPath = providers.environmentVariable("VELOCE_KEYSTORE").orNull
    if (!signingPath.isNullOrBlank()) {
        signingConfigs {
            create("veloce") {
                storeFile = file(signingPath)
                storeType = "PKCS12"
                keyAlias = "veloce"
                storePassword = providers.environmentVariable("VELOCE_STORE_PASSWORD").get()
                keyPassword = providers.environmentVariable("VELOCE_STORE_PASSWORD").get()
            }
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("veloce")
    }
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }
    packaging {
        jniLibs {
            /*
             * Like hiddify-app: store the Go core compressed in the APK;
             * Android extracts it at install. Much smaller download.
             */
            useLegacyPackaging = true
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}
dependencies {
    implementation(files("libs/hiddify-core.aar"))
    implementation("com.squareup.wire:wire-grpc-client:6.4.7")
    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

wire {
    kotlin {
        android = true
    }
    protoPath {
        srcDir("src/main/protos")
    }
    sourcePath {
        srcDir("src/main/protos")
        include("**")
    }
}
