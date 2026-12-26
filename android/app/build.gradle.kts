import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.isFile) {
        FileInputStream(keystorePropsFile).use { load(it) }
    }
}
val releaseStorePath = keystoreProps.getProperty("storeFile")?.trim().orEmpty()
val releaseStoreFile = if (releaseStorePath.isNotEmpty()) {
    val candidate = rootProject.file(releaseStorePath)
    if (candidate.isFile) candidate else file(releaseStorePath)
} else {
    null
}
val hasReleaseSigning = releaseStoreFile != null &&
    releaseStoreFile.isFile &&
    !keystoreProps.getProperty("storePassword").isNullOrBlank() &&
    !keystoreProps.getProperty("keyAlias").isNullOrBlank() &&
    !keystoreProps.getProperty("keyPassword").isNullOrBlank()

val allowUnsignedRelease = project.hasProperty("allowUnsignedRelease") &&
    project.property("allowUnsignedRelease").toString().equals("true", ignoreCase = true)
val releaseTaskRequested = gradle.startParameter.taskNames.any {
    it.contains("Release", ignoreCase = true)
}
if (releaseTaskRequested && !hasReleaseSigning && !allowUnsignedRelease) {
    throw GradleException(
        "Missing release signing config (android/keystore.properties). Pass -PallowUnsignedRelease=true to explicitly build unsigned."
    )
}

android {
    namespace = "com.solenne.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.solenne.app"
        minSdk = 29
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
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
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

val verifyFaceViewerAssets by tasks.registering {
    val viewerHtml = file("src/main/assets/face-viewer/viewer.html")
    val syncScript = rootProject.file("../scripts/sync-faces.mjs")
    doLast {
        if (!viewerHtml.isFile && syncScript.isFile) {
            logger.lifecycle("[Solenne] Missing face-viewer/viewer.html — running node scripts/sync-faces.mjs...")
            exec {
                workingDir = rootProject.file("..")
                commandLine("node", "scripts/sync-faces.mjs")
                isIgnoreExitValue = false
            }
        }
        if (!viewerHtml.isFile) {
            throw GradleException(
                "Missing ${viewerHtml.path}. Run `node scripts/sync-faces.mjs` from the repo root (requires Node.js 18+)."
            )
        }
        if (syncScript.isFile) {
            val checkResult = runCatching {
                exec {
                    workingDir = rootProject.file("..")
                    commandLine("node", "scripts/sync-faces.mjs", "--check")
                    isIgnoreExitValue = true
                }
            }.getOrNull()
            if (checkResult != null && checkResult.exitValue != 0) {
                logger.lifecycle("[Solenne] face-viewer assets drifted — auto-running node scripts/sync-faces.mjs...")
                exec {
                    workingDir = rootProject.file("..")
                    commandLine("node", "scripts/sync-faces.mjs")
                    isIgnoreExitValue = false
                }
            }
        }
    }
}

tasks.named("preBuild") {
    dependsOn(verifyFaceViewerAssets)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.webkit:webkit:1.12.1")
    val cameraxVersion = "1.3.4"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
    implementation("com.google.mlkit:barcode-scanning:17.2.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}