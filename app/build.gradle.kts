plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Nummer des Builds und Name des Repositorys.
// GitHub setzt GITHUB_RUN_NUMBER und GITHUB_REPOSITORY beim Bauen automatisch,
// so stimmt die Versionsnummer auch dann, wenn die Bau-Anleitung nichts mitgibt.
val buildNumber = ((project.findProperty("buildNumber") as String?)?.toIntOrNull())
    ?: System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
    ?: 0
val ghRepo = ((project.findProperty("ghRepo") as String?)?.takeIf { it.isNotBlank() })
    ?: System.getenv("GITHUB_REPOSITORY")
    ?: ""

android {
    namespace = "at.taxikasse.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "at.taxikasse.app"
        minSdk = 26
        targetSdk = 34
        // 100 + Build-Nummer: jede neue Version hat eine höhere Nummer
        versionCode = 100 + buildNumber
        versionName = "1.0.$buildNumber"
        buildConfigField("String", "GH_REPO", "\"$ghRepo\"")
    }

    buildFeatures { buildConfig = true }

    // Fester Schlüssel: Updates lassen sich immer über die alte Version installieren,
    // deine eingetragenen Zahlen bleiben erhalten.
    signingConfigs {
        create("taxikasse") {
            storeFile = file("taxikasse.keystore")
            storePassword = "taxikasse2026"
            keyAlias = "taxikasse"
            keyPassword = "taxikasse2026"
        }
    }

    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("taxikasse") }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("taxikasse")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
