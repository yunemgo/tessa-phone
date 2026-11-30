plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val vc = (project.findProperty("vc") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "com.yunus.tessa"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.yunus.tessa"
        minSdk = 29
        targetSdk = 34
        versionCode = vc
        versionName = "1.$vc"
    }

    // Her derlemede aynı anahtarla imzala: telefon güncellemeyi eskinin üstüne kurabilsin
    signingConfigs {
        create("tessa") {
            storeFile = file("tessa.jks")
            storePassword = "tessa123"
            keyAlias = "tessa"
            keyPassword = "tessa123"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("tessa") }
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core:1.12.0") // FileProvider (güncelleme kurulumu için)
}
