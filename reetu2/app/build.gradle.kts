plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.chaquopy)
}

val reetKeystorePath = System.getenv("REET_KEYSTORE_PATH").orEmpty()
val reetKeystorePass = System.getenv("REET_KEYSTORE_PASS").orEmpty()
val reetKeyAlias = System.getenv("REET_KEY_ALIAS").orEmpty()
val reetKeyPass = System.getenv("REET_KEY_PASS").orEmpty()
val hasReetSigning = reetKeystorePath.isNotBlank() &&
    file(reetKeystorePath).exists() &&
    reetKeystorePass.isNotBlank() &&
    reetKeyAlias.isNotBlank() &&
    reetKeyPass.isNotBlank()

fun gradleEscape(raw: String): String =
    "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.reet.reetu2"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.reet.reetu2"
        minSdk = 33
        targetSdk = 36
        versionCode = System.getenv("REET_VERSION_CODE")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        versionName = System.getenv("REET_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        // Empty in public CI builds unless explicitly supplied in a private/local environment.
        buildConfigField("String", "PRESET_GROQ_KEY", gradleEscape(System.getenv("REET_PRESET_GROQ_KEY").orEmpty()))
        buildConfigField("String", "FREELLMAPI_BASE_URL", gradleEscape(System.getenv("REET_FREELLMAPI_BASE_URL").orEmpty()))
        buildConfigField("String", "FREELLMAPI_API_KEY", gradleEscape(System.getenv("REET_FREELLMAPI_API_KEY").orEmpty()))
        // Public OAuth client ID (not a secret). Blank keeps Google Sign-In disabled with honest guidance.
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", gradleEscape(System.getenv("REET_GOOGLE_WEB_CLIENT_ID").orEmpty()))
    }

    signingConfigs {
        if (hasReetSigning) {
            create("reet") {
                storeFile = file(reetKeystorePath)
                storePassword = reetKeystorePass
                keyAlias = reetKeyAlias
                keyPassword = reetKeyPass
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            if (hasReetSigning) {
                signingConfig = signingConfigs.getByName("reet")
            }
        }
        release {
            isMinifyEnabled = false
            if (hasReetSigning) {
                signingConfig = signingConfigs.getByName("reet")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    androidResources {
        noCompress += listOf("mgz", "json", "zip")
    }

    testOptions {
        unitTests.all {
            it.testLogging {
                events("failed", "skipped")
                showStandardStreams = true
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        jvmToolchain(17)
    }

    packaging {
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
            )
        }
    }
}

chaquopy {
    defaultConfig {
        version = "3.12"
        extractPackages("mithi_tts")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    implementation(libs.pdfbox.android)
    implementation(libs.onnxruntime.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.play.services.auth)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.coil.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.onnxruntime.jvm)
    testImplementation("org.json:json:20231013")
    androidTestImplementation(libs.androidx.test.junit)
}
