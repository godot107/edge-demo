plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.willieman.edgedemo"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.williemaize.petcheck"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }
    buildTypes {
        release {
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
    androidResources {
        noCompress += "onnx"          // models are memory-mapped straight from the APK
    }
}

// The models, preprocessing contract and test photos come from the web demo (built by
// `python -m edgedemo.export`), so the browser and the phone run the very same files.
val copyModels by tasks.registering(Copy::class) {
    from("../../web/models") { include("pet_int8.onnx", "pet_fp32.onnx", "pet.json") }
    from("../../web/samples") { into("samples") }
    into("src/main/assets")
}
tasks.named("preBuild") { dependsOn(copyModels) }

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    testImplementation("junit:junit:4.13.2")
}
