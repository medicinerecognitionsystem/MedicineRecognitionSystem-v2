import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "np.edu.mrs.swetsandhya"
    compileSdk = 36

    defaultConfig {
        applicationId = "np.edu.mrs.swetsandhya"
        // ImageDecoder, used to convert HEIC photos, arrived in 28.
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        val baseUrl = providers.gradleProperty("mrsBaseUrl").get().trimEnd('/')
        buildConfigField("String", "MRS_BASE_URL", "\"$baseUrl\"")
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    // android.util.Log does nothing in unit tests, instead of throwing.
    testOptions.unitTests.isReturnDefaultValues = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.concurrent.futures)
    implementation(libs.kotlinx.coroutines.android)
    // The bundled model: works offline and from the first scan.
    implementation(libs.mlkit.text.recognition)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // The org.json in android.jar is a stub on the JVM.
    testImplementation(libs.json)
}
