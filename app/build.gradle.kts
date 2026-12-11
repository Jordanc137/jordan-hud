plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.jordan.jarvislauncher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.jordan.jarvislauncher"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "4.0"
    }

    signingConfigs {
        // The default auto-generated debug keystore. It lets `assembleRelease`
        // produce an installable, R8-obfuscated APK for local testing and demos
        // without committing any private key to the repository.
        //
        // For real distribution (Play Store / public download), create your own
        // release keystore and point a new signingConfig at it via a local,
        // UNCOMMITTED keystore.properties file. See README -> "Release builds".
        getByName("debug") {
            // uses the default debug keystore
        }
    }

    buildTypes {
        release {
            // R8: shrink, optimize and obfuscate. This protects the *distributed
            // APK* from casual reverse engineering (class/method names are
            // renamed and unused code is stripped). It does not, and cannot,
            // hide the source that is published in this repository.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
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
        viewBinding = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
}
