import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Optional build settings, from -P flags, environment variables or android/local.properties:
//   BYTEWATCH_URL   your ByteWatch server, added as a default addon (e.g. https://your-app.onrender.com)
//   SIGNING_STORE_FILE / SIGNING_STORE_PASSWORD / SIGNING_KEY_ALIAS / SIGNING_KEY_PASSWORD   release signing
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun setting(name: String): String? =
    (project.findProperty(name) as String?) ?: System.getenv(name) ?: localProps.getProperty(name)

val webDir = layout.buildDirectory.dir("generated/web")
val copyWebApp by tasks.registering(Sync::class) {
    // Bundle the web UI from ../../app into the APK's assets at assets/app/
    from(rootProject.file("../app")) { exclude("sw.js") }
    into(webDir.map { it.dir("app") })
}

android {
    namespace = "com.bytewatch.player"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bytewatch.player"
        minSdk = 26
        targetSdk = 35
        versionCode = (setting("VERSION_CODE") ?: "1").toInt()
        versionName = setting("VERSION_NAME") ?: "1.0.0"
        buildConfigField("String", "BYTEWATCH_URL", "\"${(setting("BYTEWATCH_URL") ?: "").replace("\"", "")}\"")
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
            isMinifyEnabled = false
            // Without a release key, sign with the debug key so the APK still installs.
            signingConfig = signingConfigs.getByName(if (releaseStore != null) "release" else "debug")
        }
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    sourceSets["main"].assets.srcDir(webDir)
}

tasks.named("preBuild") { dependsOn(copyWebApp) }

dependencies {
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
}
