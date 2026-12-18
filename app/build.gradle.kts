plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Permanent signing key. Values come ONLY from environment variables (GitHub Actions Secrets in CI);
// nothing secret is stored in this repository. Without them the build still works (default debug key,
// unsigned release) so forks and local builds are never broken.
val talhaKeystorePath = System.getenv("TALHA_KEYSTORE_PATH").orEmpty()
val talhaStorePassword = System.getenv("TALHA_KEYSTORE_PASSWORD").orEmpty()
val talhaKeyAlias = System.getenv("TALHA_KEY_ALIAS").orEmpty()
val talhaKeyPassword = System.getenv("TALHA_KEY_PASSWORD").orEmpty()
val hasTalhaSigning = talhaKeystorePath.isNotBlank() && talhaStorePassword.isNotBlank() &&
    talhaKeyAlias.isNotBlank() && talhaKeyPassword.isNotBlank() && File(talhaKeystorePath).isFile

android {
    namespace = "com.talhacloud"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.talhacloud"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasTalhaSigning) {
            create("talha") {
                storeFile = File(talhaKeystorePath)
                storePassword = talhaStorePassword
                keyAlias = talhaKeyAlias
                keyPassword = talhaKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            // Same certificate for debug and release so ONE SHA-1 works for Google OAuth.
            if (hasTalhaSigning) signingConfig = signingConfigs.getByName("talha")
        }
        release {
            if (hasTalhaSigning) signingConfig = signingConfigs.getByName("talha")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    // Part 3: Google Identity Services (AuthorizationClient). No Firebase, no Google API client library.
    implementation(libs.play.services.auth)

    // Dependency only in Part 1; scheduling is implemented in Part 5.
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // android.jar's org.json is stubbed in JVM unit tests; use the real implementation there.
    testImplementation(libs.org.json)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
