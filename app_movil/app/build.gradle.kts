plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.controlacceso.appmovil"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.controlacceso.appmovil"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        val apiModo = ((project.findProperty("API_MODO") as? String) ?: "central").replace("\"", "")
        val apiUrlCentral = ((project.findProperty("API_URL_CENTRAL") as? String) ?: "https://raspberrypi.local:8000/").replace("\"", "")
        val apiUrlExterior = ((project.findProperty("API_URL_EXTERIOR") as? String) ?: "https://nodo-exterior.local:8000/").replace("\"", "")
        val apiUrlInterior = ((project.findProperty("API_URL_INTERIOR") as? String) ?: "https://nodo-interior.local:8000/").replace("\"", "")

        buildConfigField("String", "API_MODO", "\"$apiModo\"")
        buildConfigField("String", "API_URL_CENTRAL", "\"$apiUrlCentral\"")
        buildConfigField("String", "API_URL_EXTERIOR", "\"$apiUrlExterior\"")
        buildConfigField("String", "API_URL_INTERIOR", "\"$apiUrlInterior\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp.logging.interceptor)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}