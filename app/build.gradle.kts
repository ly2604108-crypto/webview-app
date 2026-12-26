plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val storeFilePath = System.getenv("KEYSTORE_FILE")
val storePasswordVal = System.getenv("KEYSTORE_PASSWORD")
val keyAliasVal = System.getenv("KEY_ALIAS")
val keyPasswordVal = System.getenv("KEY_PASSWORD")
val hasReleaseSigning = !storeFilePath.isNullOrBlank() &&
    !storePasswordVal.isNullOrBlank() &&
    !keyAliasVal.isNullOrBlank() &&
    !keyPasswordVal.isNullOrBlank()

android {
    namespace = "com.example.adapp"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.adapp"
        minSdk = 24
        targetSdk = 34
        versionCode = 3
        versionName = "1.2"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(storeFilePath)
                storePassword = storePasswordVal
                keyAlias = keyAliasVal
                keyPassword = keyPasswordVal
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.unity3d.ads:unity-ads:4.12.2")
    implementation("com.ironsource.sdk:mediationsdk:8.4.0")
    implementation("com.ironsource.adapters:unityadsadapter:4.3.43")
}
