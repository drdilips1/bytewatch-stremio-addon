plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("io.github.takahirom.roborazzi")
}

fun setting(name: String): String? = (project.findProperty(name) as String?) ?: System.getenv(name)

android {
    namespace = "com.cinemora.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cinemora.app"
        minSdk = 26
        targetSdk = 35
        versionCode = (setting("VERSION_CODE") ?: "28").toInt()
        versionName = setting("VERSION_NAME") ?: "1.8.2"
    }

    val releaseStore = setting("SIGNING_STORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = releaseStore
            storePassword = setting("SIGNING_STORE_PASSWORD")
            keyAlias = setting("SIGNING_KEY_ALIAS")
            keyPassword = setting("SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            // Phase 7: R8 removes unused code and resources (smaller APK, faster start). Names are kept; see proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseStore != null) "release" else "debug")
        }
    }

    buildFeatures { compose = true }
    // Phones are ARM; the FFmpeg decoder's x86 builds (emulators only) would add 3 MB.
    packaging { jniLibs { excludes += listOf("lib/x86/libffmpegJNI.so", "lib/x86_64/libffmpegJNI.so") } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric downloads its Android runtime from Maven Central; allow a mirror.
            it.systemProperty("robolectric.dependency.repo.url", setting("ROBOLECTRIC_REPO") ?: "https://repo1.maven.org/maven2")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // SMB 2/3 client for network folders (Phase 4).
    implementation("com.hierynomus:smbj:0.13.0")
    // Lists a computer's shared folders (SRVSVC over SMB), so the user can pick one instead of typing it.
    implementation("com.rapid7.client:dcerpc:0.12.13") { exclude(group = "com.hierynomus", module = "smbj") }
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")

    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    // Media session: lock-screen and notification controls, Bluetooth buttons, Wear OS / Galaxy Watch.
    implementation("androidx.media3:media3-session:$media3")
    // Chromecast: Media3's CastPlayer (brings Google's Cast framework) and Android's route discovery.
    implementation("androidx.media3:media3-cast:$media3")
    implementation("androidx.mediarouter:mediarouter:1.7.0")
    // GPU colour adjustment (brightness, contrast, saturation); only runs while the user has colour on.
    implementation("androidx.media3:media3-effect:$media3")
    // FFmpeg audio decoder (TrueHD, DTS, and other sound formats phones lack), built for Media3 by Jellyfin.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
