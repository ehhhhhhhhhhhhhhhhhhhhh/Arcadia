plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.bibliotecayt"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bibliotecayt"
        minSdk = 24
        targetSdk = 34
        versionCode = 6
        versionName = "6.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }  // sin x86: APK mucho más chico
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // youtubedl-android necesita extraer las librerías nativas (python, ffmpeg)
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")            // ya llega con Coil; se declara para el filtro de imágenes (mismo número que Coil 2.7)
    implementation("com.google.guava:guava:33.3.1-android")           // Futures para el botón ♥ de la notificación
    implementation("androidx.documentfile:documentfile:1.0.1")      // carpeta de descargas elegible
    implementation("androidx.profileinstaller:profileinstaller:1.4.1") // perfil de arranque: app más fluida en release
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Motor de descarga (yt-dlp + ffmpeg empaquetados)
    implementation("io.github.junkfood02.youtubedl-android:library:0.17.2")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.17.2")

    testImplementation("junit:junit:4.13.2")   // solo para las pruebas; no entra en el APK
    testImplementation("org.json:json:20231013")   // org.json real para las pruebas en la JVM (en el celular lo trae Android)
}
