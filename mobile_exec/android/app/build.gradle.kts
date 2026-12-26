plugins {
    id("com.android.application")
    id("kotlin-android")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

import groovy.json.JsonSlurper
import java.util.Base64
import java.util.Properties

// The release signing key, never the debug key (owner, 2026-11-03 - as OrbixPOS). Kept outside
// git: android/key.properties (git-ignored; dist/build-hq.ps1 copies it from dist/android-signing)
// names the keystore and its passwords. Every update of a brand's app must be signed with this
// same key, or phones refuse it as an update.
val keyProperties = Properties().apply {
    val f = rootProject.file("key.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKey = keyProperties.getProperty("storeFile") != null

// The server this build is told to use (build-hq.ps1 passes HQ_HOST), or null: then the brand's own.
val builtForServer: String? = (project.findProperty("dart-defines") as String?)
    ?.split(",")
    ?.map { String(Base64.getDecoder().decode(it)) }
    ?.firstOrNull { it.startsWith("HQ_HOST=") }
    ?.removePrefix("HQ_HOST=")

// Unencrypted traffic (G-05) is allowed only where it is needed: the generic app (a shop's own
// server on its local network has no certificate) and a brand whose server is still http://.
// lib/core/config/hq_config.dart holds the same rule for the app's own requests.
fun allowsCleartext(brandDir: File): Boolean {
    if (brandDir.name == "orbix") return true
    val profile = JsonSlurper().parse(File(brandDir, "brand.json")) as Map<*, *>
    val server = builtForServer ?: profile["server"]?.toString().orEmpty()
    return !server.startsWith("https://")
}

android {
    namespace = "net.otapp.orbix.hq"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_17.toString()
    }

    defaultConfig {
        // OrbixHQ application ID — owned by OTAPP (net.otapp.orbix.hq).
        applicationId = "net.otapp.orbix.hq"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        minSdk = flutter.minSdkVersion
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }

    // ONE FLAVOR PER BRAND, discovered from mobile_exec/brands/<id>/brand.json
    // — adding a customer is `python tool/brand.py new ...`, never an edit here.
    // `orbix` is the generic app and keeps net.otapp.orbix.hq; a customer brand
    // is its own app beside it (net.otapp.orbix.hq.<id>), with its own name and
    // icon from brands/<id>/generated/android/res. Build with dist/build-hq.ps1,
    // which also passes the brand's dart-defines (lib/app/brand.dart).
    flavorDimensions += "brand"
    val brandDirs = (file("../../brands").listFiles() ?: emptyArray())
        .filter { File(it, "brand.json").isFile }
        .sortedBy { it.name }
    productFlavors {
        brandDirs.forEach { dir ->
            create(dir.name) {
                dimension = "brand"
                if (dir.name != "orbix") applicationIdSuffix = "." + dir.name
                manifestPlaceholders["usesCleartext"] = allowsCleartext(dir).toString()
            }
        }
    }
    sourceSets {
        brandDirs.forEach { dir ->
            val res = File(dir, "generated/android/res")
            if (res.isDirectory) getByName(dir.name).res.srcDir(res)
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keyProperties.getProperty("storeFile"))
                storePassword = keyProperties.getProperty("storePassword")
                keyAlias = keyProperties.getProperty("keyAlias")
                keyPassword = keyProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Never the debug key. Without android/key.properties a release build stops below.
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
}

// A release APK without the release key would be unsigned or debug-signed: refuse to build it.
gradle.taskGraph.whenReady {
    val release = allTasks.any { it.name.contains("Release") && it.project == project }
    if (release && !hasReleaseKey) {
        throw GradleException(
            "No release signing key: create android/key.properties (see dist/android-signing). " +
                "Release builds are never signed with the debug key.")
    }
}

flutter {
    source = "../.."
}

dependencies {
    // The app lock's fingerprint prompt (local_auth, G-33) needs an AppCompat launch theme on
    // Android 8 and below; this makes that theme available whatever local_auth pulls in.
    implementation("androidx.appcompat:appcompat:1.6.1")
}
