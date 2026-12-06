plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "de.benni.vhscam"
    compileSdk = 34
    defaultConfig {
        applicationId = "de.benni.vhscam"
        minSdk = 24
        // 33: AUSBC 3.2.7 registriert Receiver ohne RECEIVER_EXPORTED-Flag -> crasht bei 34
        targetSdk = 33
        versionCode = 1
        versionName = "1.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    buildTypes {
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("debug") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { viewBinding = false }
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation("com.github.jiangdongguo.AndroidUSBCamera:libausbc:3.2.7") {
        exclude(group = "com.zlc.glide")
        exclude(group = "com.gyf.immersionbar")
    }
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.fragment:fragment-ktx:1.6.2")
}
