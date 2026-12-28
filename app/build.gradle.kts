import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Release-Signierung aus keystore.properties (nicht einchecken). Fehlt die Datei, bleibt der Release-Build unsigniert.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) FileInputStream(keystorePropsFile).use { load(it) }
}

android {
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    namespace = "de.bgghome.gwand"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.bgghome.gwand"
        minSdk = 26
        targetSdk = 36
        versionCode = (property("gwand.versionCode") as String).toInt()
        versionName = property("gwand.versionName") as String
    }

    signingConfigs {
        create("release") {
            if (keystorePropsFile.exists()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Debug mit dem Release-Schluessel signieren: Wechsel zwischen Debug und Release ohne Neuinstallation
            if (keystorePropsFile.exists()) signingConfig = signingConfigs.getByName("release")
        }
        release {
            isMinifyEnabled = true
            vcsInfo { include = false }
            if (keystorePropsFile.exists()) signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { compose = true }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
}

dependencies {
    implementation(project(":core"))
    // QR-Code scannen (Verbinden mit Gramps Desktop): ZXing core (Java, Apache 2.0, ohne native Teile, ohne Google-Dienste) und CameraX
    implementation("com.google.zxing:core:3.6.0")
    implementation("androidx.camera:camera-camera2:1.5.2")
    implementation("androidx.camera:camera-lifecycle:1.5.2")
    implementation("androidx.camera:camera-view:1.5.2")
}
