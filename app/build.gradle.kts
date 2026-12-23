import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "cc.gaoxun.mp3player"
    compileSdk = 36

    defaultConfig {
        applicationId = "cc.gaoxun.mp3player"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.2"
    }

    // Lists the app's languages so Android 13+ offers them in Settings > Apps > Language.
    androidResources { generateLocaleConfig = true }

    signingConfigs {
        create("release") {
            val store = System.getenv("MP3PLAYER_KEYSTORE")
            if (store != null) {
                storeFile = file(store)
                storePassword = System.getenv("MP3PLAYER_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MP3PLAYER_KEY_ALIAS")
                keyPassword = System.getenv("MP3PLAYER_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = if (System.getenv("MP3PLAYER_KEYSTORE") != null)
                signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    val media3 = "1.9.4"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-ktx:1.11.0")
    testImplementation("junit:junit:4.13.2")
}
