plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.sergiocant9708.granjaedit"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.sergiocant9708.granjaedit"
        minSdk = 30
        targetSdk = 35
        versionCode = 11
        versionName = "0.10.0"
    }
    // La llave viene de los secretos de GitHub; no se guarda en el repositorio.
    val llave = System.getenv("SIGNING_STORE")
    if (llave != null) {
        signingConfigs {
            create("propia") {
                storeFile = file(llave)
                storePassword = System.getenv("SIGNING_PASSWORD")
                keyAlias = "granja"
                keyPassword = System.getenv("SIGNING_PASSWORD")
            }
        }
        buildTypes {
            getByName("debug") { signingConfig = signingConfigs.getByName("propia") }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    // API oficial de iAdb (FileContainer/iAdb-api, licencia MIT).
    implementation(files("libs/aidl-release.aar", "libs/shared-release.aar", "libs/api-release.aar", "libs/provider-release.aar"))
    implementation("androidx.annotation:annotation:1.8.2")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
}
