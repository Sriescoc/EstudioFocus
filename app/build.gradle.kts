plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.estudio.focus"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.estudio.focus"
        minSdk = 26
        targetSdk = 34
        versionCode = 19
        versionName = "19.0"
    }

    // Firma fija: la misma clave en cada build para que las actualizaciones se instalen
    // encima de la version anterior y conserven los datos.
    signingConfigs {
        create("stable") {
            storeFile = rootProject.file("keystore/estudiofocus.jks")
            storePassword = "estudiofocus2027"
            keyAlias = "estudiofocus"
            keyPassword = "estudiofocus2027"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("stable")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("stable")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = false
    }
}

// Sin dependencias externas: solo el framework de Android.
dependencies {
}
