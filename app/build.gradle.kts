plugins {
    alias(libs.plugins.android.application)
}

// Android only installs an update signed with the same key, so debug and release share this one when it exists.
// Without it (a fresh clone, say) debug falls back to Android's own debug key and release comes out unsigned.
val signingKey = rootProject.file("signing.p12")

android {
    namespace = "personal.cartalk"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "personal.cartalk"
        minSdk = 29
        targetSdk = 34
        versionCode = 6
        versionName = "0.6"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val personal = if (signingKey.exists()) {
        signingConfigs.create("personal") {
            val password = providers.environmentVariable("SIGNING_PASSWORD").orElse("cartalk").get()
            storeFile = signingKey
            storeType = "PKCS12"
            storePassword = password
            keyAlias = "cartalk"
            keyPassword = password
        }
    } else {
        null
    }

    buildTypes {
        debug {
            personal?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            personal?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Declaring this would also offer the app for "play ..." voice requests. Undecided, so it warns for now.
        warning += "MissingIntentFilterForMediaSearch"
    }
}

dependencies {
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
