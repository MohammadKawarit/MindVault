plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    kotlin("kapt")
    id("io.objectbox")
}

android {
    namespace = "com.mindvault.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mindvault.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        val openAiApiKey = (project.findProperty("OPENAI_API_KEY") as String?) ?: ""
        val openAiModel = (project.findProperty("OPENAI_MODEL") as String?) ?: "gpt-4o-mini"
        val openAiBaseUrl = (project.findProperty("OPENAI_BASE_URL") as String?) ?: "https://api.openai.com/v1"
        val aiPackUrl = (project.findProperty("AI_PACK_URL") as String?) ?: ""
        val aiPackVersion = (project.findProperty("AI_PACK_VERSION") as String?) ?: ""
        val aiPackSha256 = (project.findProperty("AI_PACK_SHA256") as String?) ?: ""
        val autoDownloadAiPack = ((project.findProperty("AUTO_DOWNLOAD_AI_PACK") as String?) ?: "true").toBoolean()
        buildConfigField("String", "OPENAI_API_KEY", "\"${openAiApiKey.replace("\"", "\\\"")}\"")
        buildConfigField("String", "OPENAI_MODEL", "\"${openAiModel.replace("\"", "\\\"")}\"")
        buildConfigField("String", "OPENAI_BASE_URL", "\"${openAiBaseUrl.replace("\"", "\\\"")}\"")
        buildConfigField("String", "AI_PACK_URL", "\"${aiPackUrl.replace("\"", "\\\"")}\"")
        buildConfigField("String", "AI_PACK_VERSION", "\"${aiPackVersion.replace("\"", "\\\"")}\"")
        buildConfigField("String", "AI_PACK_SHA256", "\"${aiPackSha256.replace("\"", "\\\"")}\"")
        buildConfigField("boolean", "AUTO_DOWNLOAD_AI_PACK", autoDownloadAiPack.toString())
    }

    buildTypes {
        debug {
            packaging {
                jniLibs {
                    // Android 16 rejects some third-party native libs in-place when they are not
                    // 16 KB aligned. Extracting them for debug restores installability while we
                    // keep iterating on the product experience.
                    useLegacyPackaging = true
                }
            }
        }
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        viewBinding = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(project(":ai"))
    implementation(project(":worker"))

    // ObjectBox
    implementation("io.objectbox:objectbox-android:${rootProject.extra["objectboxVersion"]}")
    implementation("io.objectbox:objectbox-kotlin:${rootProject.extra["objectboxVersion"]}")

    // AndroidX Core
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")

    // Constraint Layout
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")

    // Lifecycle components
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-livedata-ktx:2.7.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Koin for Dependency Injection
    implementation("io.insert-koin:koin-android:3.5.0")
    implementation("io.insert-koin:koin-androidx-navigation:3.5.0")

    // Navigation Component
    implementation("androidx.navigation:navigation-fragment-ktx:2.7.7")
    implementation("androidx.navigation:navigation-ui-ktx:2.7.7")

    // Glide for image loading
    implementation("com.github.bumptech.glide:glide:4.14.2")
    kapt("com.github.bumptech.glide:compiler:4.14.2")

    // Room (for resolving AppDatabase from data module)
    implementation("androidx.room:room-runtime:2.6.1")

    // Activity (for ActivityResultContracts etc.)
    implementation("androidx.activity:activity-ktx:1.8.2")

    // Biometric
    implementation("androidx.biometric:biometric:1.1.0")

    // WorkManager
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // Google Play Billing Library
    implementation("com.android.billingclient:billing-ktx:6.1.0")

    // Testing
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
}
