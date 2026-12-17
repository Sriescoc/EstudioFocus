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
        versionCode = 21
        versionName = "21.0"
    }

    // Firma fija: la misma clave en cada build para que las actualizaciones se instalen
    // encima de la version anterior y conserven los datos.
    //
    // Las contrasenas NO viven en el repositorio. Salen del entorno (EF_STORE_PASSWORD y
    // EF_KEY_PASSWORD, que en el CI vienen de los secretos de Actions) o de gradle.properties
    // en la carpeta del usuario, que no se versiona:
    //   efStorePassword=...
    //   efKeyPassword=...
    // La llave sigue siendo la misma: los APK se instalan encima de los anteriores.
    val firmaStorePassword: String =
        System.getenv("EF_STORE_PASSWORD") ?: (project.findProperty("efStorePassword") as String? ?: "")
    val firmaKeyPassword: String =
        System.getenv("EF_KEY_PASSWORD") ?: (project.findProperty("efKeyPassword") as String? ?: "")

    signingConfigs {
        create("stable") {
            storeFile = rootProject.file("keystore/estudiofocus.jks")
            storePassword = firmaStorePassword
            keyAlias = "estudiofocus"
            keyPassword = firmaKeyPassword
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

    // La prueba U1 del modelo corre en la JVM, sin telefono. Necesita que las clases de
    // android.jar devuelvan valores por defecto en vez de lanzar "Stub!".
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// Sin dependencias externas en la app: solo el framework de Android.
// Las dos de abajo son solo para las pruebas, no entran al APK.
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}
