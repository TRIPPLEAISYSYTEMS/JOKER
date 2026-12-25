plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ciVersionCode = (System.getenv("JOKER_VERSION_CODE")
    ?: project.findProperty("jokerVersionCode")?.toString())?.toIntOrNull()
val ciVersionName = (System.getenv("JOKER_VERSION_NAME")
    ?: project.findProperty("jokerVersionName")?.toString())?.takeIf { it.isNotBlank() }

val customStorePath = System.getenv("JOKER_KEYSTORE_PATH")
val customStorePass = System.getenv("JOKER_KEYSTORE_PASSWORD")
val customKeyAlias = System.getenv("JOKER_KEY_ALIAS")
val customKeyPass = System.getenv("JOKER_KEY_PASSWORD")
val hasCustomSigning = !customStorePath.isNullOrBlank() &&
    !customStorePass.isNullOrBlank() &&
    !customKeyAlias.isNullOrBlank() &&
    !customKeyPass.isNullOrBlank() &&
    file(customStorePath).exists()

android {
    namespace = "com.joker.bthid"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.joker.bthid"
        minSdk = 28 // BluetoothHidDevice requires Android 9 (API 28) or higher
        targetSdk = 35
        versionCode = (ciVersionCode ?: 2).coerceAtLeast(1)
        versionName = ciVersionName ?: "1.0.1"
    }

    if (hasCustomSigning) {
        signingConfigs {
            create("stable") {
                storeFile = file(customStorePath!!)
                storePassword = customStorePass
                keyAlias = customKeyAlias
                keyPassword = customKeyPass
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (hasCustomSigning) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
        release {
            isMinifyEnabled = false
            if (hasCustomSigning) {
                signingConfig = signingConfigs.getByName("stable")
            }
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
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
