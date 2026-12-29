plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.example.fitnesskindv6"
    compileSdk = 36

    val resolvedVersionCode = (project.findProperty("appVersionCode")?.toString()?.toIntOrNull()
        ?: System.getenv("APP_VERSION_CODE")?.toIntOrNull()
        ?: 3).coerceAtLeast(3)
    val resolvedVersionName = project.findProperty("appVersionName")?.toString()?.takeIf { it.isNotBlank() }
        ?: System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() }
        ?: "2.1.$resolvedVersionCode"
    val resolvedGitCommit = (project.findProperty("appGitCommit")?.toString()
        ?: System.getenv("APP_GIT_COMMIT")
        ?: System.getenv("GITHUB_SHA")
        ?: "").trim().replace("\"", "")
    val resolvedBuiltAtBerlin = (project.findProperty("appBuiltAtBerlin")?.toString()
        ?: System.getenv("APP_BUILT_AT_BERLIN")
        ?: "").trim().replace("\"", "")

    val ksPath = (project.findProperty("androidKeystorePath")?.toString()
        ?: System.getenv("ANDROID_KEYSTORE_PATH")
        ?: "").trim()
    val ksPassword = project.findProperty("androidKeystorePassword")?.toString()
        ?: System.getenv("ANDROID_KEYSTORE_PASSWORD")
        ?: ""
    val ksAlias = project.findProperty("androidKeyAlias")?.toString()
        ?: System.getenv("ANDROID_KEY_ALIAS")
        ?: ""
    val ksKeyPassword = project.findProperty("androidKeyPassword")?.toString()
        ?: System.getenv("ANDROID_KEY_PASSWORD")
        ?: ksPassword
    val hasReleaseKeystore = ksPath.isNotEmpty() && file(ksPath).exists() && ksPassword.isNotEmpty() && ksAlias.isNotEmpty()

    defaultConfig {
        applicationId = "com.example.fitnesskindv6"
        minSdk = 29
        targetSdk = 36
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        buildConfigField("String", "APP_GIT_COMMIT", "\"$resolvedGitCommit\"")
        buildConfigField("String", "APP_BUILT_AT_BERLIN", "\"$resolvedBuiltAtBerlin\"")
        buildConfigField("boolean", "APP_RELEASE_SIGNED", if (hasReleaseKeystore) "true" else "false")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("play") {
            dimension = "distribution"
            applicationId = "de.fitnesskind.app"
            buildConfigField("boolean", "IS_PLAY_STORE_BUILD", "true")
            buildConfigField("String", "DISTRIBUTION_CHANNEL", "\"play_store\"")
        }
        create("direct") {
            dimension = "distribution"
            applicationId = "com.example.fitnesskindv6"
            buildConfigField("boolean", "IS_PLAY_STORE_BUILD", "false")
            buildConfigField("String", "DISTRIBUTION_CHANNEL", "\"github_direct\"")
        }
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = ksPassword
                keyAlias = ksAlias
                keyPassword = ksKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            ndk {
                debugSymbolLevel = "FULL"
            }
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions {
        jvmTarget = "21"
        // WICHTIG: Hier müssen die Flags für die IDE und den Compiler stehen
        freeCompilerArgs = freeCompilerArgs + listOf(
            "-Xskip-metadata-version-check",
            "-Xallow-unstable-dependencies"
        )
    }

    buildFeatures {
        compose = true
        viewBinding = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // 16-KB-Page-Size-Konformitaet (Android 15+ / targetSdk 36): unkomprimierte, 16-KB-ausgerichtete native Libs
            useLegacyPackaging = false
        }
    }

    configurations.all {
        resolutionStrategy {
            force("androidx.core:core:1.15.0")
            force("androidx.core:core-ktx:1.15.0")
            force("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
            force("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
            force("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
            
            force("org.jetbrains.kotlin:kotlin-stdlib:2.1.0")
            force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.1.0")
            force("org.jetbrains.kotlin:kotlin-stdlib-common:2.1.0")
        }
    }
}

// Global für alle Kotlin-Kompilierungen (inkl. KSP)
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        freeCompilerArgs.addAll(
            "-Xskip-metadata-version-check",
            "-Xallow-unstable-dependencies"
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    
    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.analytics)
    implementation("com.google.firebase:firebase-storage")
    implementation("com.google.firebase:firebase-auth")
    
    // Google AI SDK
    implementation("com.google.ai.client.generativeai:generativeai:0.9.0")

    // WorkManager
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Room Database
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // Security
    implementation("androidx.security:security-crypto:1.1.0")
    
    // Google Maps
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    
    // Biometrics
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.media)

    // Health Connect
    implementation(libs.androidx.health.connect)

    // Image Loading
    implementation("com.github.bumptech.glide:glide:4.16.0")

    // Networking
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Pure-Java QR-Code decoding (0 native libs, 16-KB-page-size safe)
    implementation("com.google.zxing:core:3.5.3")

    // Hinweis: SceneView 0.10.0 & Filament 1.51.0 wurden komplett entfernt (16-KB-Page-Size-Fix).
    // BitMe laeuft jetzt ueber nativen 2D-Canvas-Editor (BitMeRenderer/BitMeEditorActivity) + Cloud-Bilder.

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
