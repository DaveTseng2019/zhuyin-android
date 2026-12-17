plugins {
    id("com.android.application")
}

android {
    namespace = "local.zhuyin.ime"
    compileSdk = 36

    defaultConfig {
        applicationId = "local.zhuyin.ime"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            // Signed with the local debug keystore (~/.android/debug.keystore) so that it can be installed.
            // This is not a store key. Use a real keystore before any distribution.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}