plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The release key stays outside the repository. Without these values the release APK is built
// unsigned, which is what F-Droid expects. See docs/RELEASING.md.
fun signingValue(name: String): String? =
    providers.environmentVariable(name).orElse(providers.gradleProperty(name)).orNull?.takeIf { it.isNotBlank() }

val releaseKeystore = signingValue("ATMOTUBE_KEYSTORE_FILE")

android {
    namespace = "com.gztproject.airlibre"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // A new id, so it installs next to the proof of concept instead of clashing with it.
        applicationId = "com.gztproject.airlibre"
        minSdk = 29
        targetSdk = 37
        // Plain literals: F-Droid reads them from this file. Raise versionCode for every release.
        versionCode = 20
        versionName = "2.0.0-beta.10"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = signingValue("ATMOTUBE_KEYSTORE_PASSWORD")
                keyAlias = signingValue("ATMOTUBE_KEY_ALIAS") ?: "atmotube-air"
                keyPassword = signingValue("ATMOTUBE_KEY_PASSWORD") ?: signingValue("ATMOTUBE_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            // Keeps the build reproducible from any checkout.
            vcsInfo.include = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    // F-Droid rejects the dependency list that is encrypted for Google Play.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    // Nordic BLE
    implementation(libs.nordic.scanner)
    implementation(libs.nordic.blektx)
    implementation(libs.nordic.mcumgr)

    testImplementation(libs.junit)
    // Android ships org.json; plain JVM tests need the real thing.
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
