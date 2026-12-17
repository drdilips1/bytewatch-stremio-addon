import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hindiawaaz.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.hindiawaaz.app"
        minSdk = 26
        targetSdk = 35
        // 64-bit ARM only (nearly every current phone); keeps the APK small.
        ndk { abiFilters += "arm64-v8a" }
        versionCode = 4
        versionName = "1.2.1"
    }

    // Hindi Awaaz's own key (never another app's): set by CI from the HINDIAWAAZ_* secrets.
    // Without it the build is signed with a temporary debug key.
    val keystore = System.getenv("HA_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (keystore != null) {
            create("own") {
                storeFile = keystore
                storePassword = System.getenv("HA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("HA_KEY_ALIAS")
                keyPassword = System.getenv("HA_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("own") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { checkReleaseBuilds = false }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    testImplementation("junit:junit:4.13.2")
}
