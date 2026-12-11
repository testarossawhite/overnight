plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.testarossa.overnight"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.testarossa.overnight"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Empty in every build a person installs. Only the `ci` build type
        // fills it, pointing at the dated-fixture server on the CI runner.
        buildConfigField("String", "OVERNIGHT_BASE_URL", "\"\"")
    }

    buildTypes {
        release {
            // The template leaves release unsigned, which nobody can install.
            // For this hackathon the release APK is signed with the standard
            // Android debug key so CI can build the exact installable APK from
            // a clean clone with no keystore secret anywhere in the repo.
            // Stated plainly in the README; a production release would use a
            // private keystore held outside the repo.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // CI-only twin of release: same minification, same code, one
        // difference — the backend URL points at dated real fixtures served
        // on the runner (10.0.2.2), because no API key may enter CI and the
        // production backend must not be a test dependency. This build type
        // is never released; release has no fixture path at all.
        create("ci") {
            initWith(getByName("release"))
            buildConfigField("String", "OVERNIGHT_BASE_URL", "\"http://10.0.2.2:8787\"")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.multimult)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.work.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
