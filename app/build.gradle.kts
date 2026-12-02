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

    // Gerçek (gizli) release anahtarı: GitHub Actions "Secrets" üzerinden gelir, depoda saklanmaz.
    // Ortam değişkenleri yoksa imzasız APK çıkar (yerel deneme için); CI imzasız derlemeyi reddeder.
    val ksPath = System.getenv("TESSA_KEYSTORE")
    signingConfigs {
        if (!ksPath.isNullOrEmpty()) {
            create("release") {
                storeFile = file(ksPath)
                storeType = "pkcs12"
                storePassword = System.getenv("TESSA_KS_PASS")
                keyAlias = System.getenv("TESSA_KEY_ALIAS") ?: "tessa"
                keyPassword = System.getenv("TESSA_KS_PASS")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (!ksPath.isNullOrEmpty()) signingConfig = signingConfigs.getByName("release")
        }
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
