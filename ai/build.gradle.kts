plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("io.objectbox")
}

android {
    namespace = "com.mindvault.ai"
    compileSdk = 34

    defaultConfig {
        minSdk = 26
        targetSdk = 34

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-Xskip-metadata-version-check")
    }
    sourceSets {
        getByName("main") {
            assets.srcDirs("src/main/assets")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}

dependencies {
    implementation(project(":domain"))

    // ObjectBox
    implementation("io.objectbox:objectbox-android:${rootProject.extra["objectboxVersion"]}")
    implementation("io.objectbox:objectbox-kotlin:${rootProject.extra["objectboxVersion"]}")

    // ONNX Runtime Mobile
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.16.2")

    // Google AI Edge on-device LLM task runtime
    implementation("com.google.mediapipe:tasks-genai:0.10.18")
    implementation("com.google.ai.edge.litertlm:litertlm:0.0.0-alpha03")

    // DJL SentencePiece Tokenizer
    implementation("ai.djl.sentencepiece:sentencepiece:0.36.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")
    implementation("com.google.mlkit:image-labeling:17.0.9")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
}
