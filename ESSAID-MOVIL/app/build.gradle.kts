plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.essaid.user"

    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    val configuredApiBaseUrl = providers.gradleProperty("essaid.apiBaseUrl").orNull
    val apiBaseUrl = (configuredApiBaseUrl?.takeIf { it.isNotBlank() } ?: "http://10.0.2.2:8001")
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")

    val keycloakIssuer = providers.gradleProperty("essaid.keycloakIssuer").orElse("").get()
        .replace("\\", "\\\\").replace("\"", "\\\"")
    val keycloakClientId = providers.gradleProperty("essaid.keycloakClientId").orElse("essaid-android").get()
        .replace("\\", "\\\\").replace("\"", "\\\"")
    val keycloakRedirectUri = providers.gradleProperty("essaid.keycloakRedirectUri")
        .orElse("com.essaid.user:/oauth2redirect").get()
        .replace("\\", "\\\\").replace("\"", "\\\\")

    defaultConfig {
        applicationId = "com.essaid.user"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["usesCleartextTraffic"] = "false"
        manifestPlaceholders["appAuthRedirectScheme"] = keycloakRedirectUri.substringBefore(":")

        buildConfigField("boolean", "USE_MOCK_API", "false")
        buildConfigField("String", "ESSAID_API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "ESSAID_KEYCLOAK_ISSUER", "\"$keycloakIssuer\"")
        buildConfigField("String", "ESSAID_KEYCLOAK_CLIENT_ID", "\"$keycloakClientId\"")
        buildConfigField("String", "ESSAID_KEYCLOAK_REDIRECT_URI", "\"$keycloakRedirectUri\"")
    }

    signingConfigs.getByName("debug") {
        providers.gradleProperty("essaid.debugStoreFile").orNull?.let { storeFile = file(it) }
    }

    buildTypes {
        debug {
            manifestPlaceholders["usesCleartextTraffic"] = "true"
        }
        release {
            isMinifyEnabled = false
            // Build release requiere URL HTTPS; para depurar con HTTP usa: gradlew :app:assembleDebug
            manifestPlaceholders["usesCleartextTraffic"] = "false"
            // Nota: pasa -Pessaid.apiBaseUrl=https://tuservidor.com para build release
        }
    }

    // Fail before compiling/signing a release that could only target the local
    // emulator or use cleartext traffic. Debug keeps the emulator default.
    tasks.configureEach {
        if (name == "preReleaseBuild") {
            doFirst {
                val releaseUrl = configuredApiBaseUrl?.trim()
                if (releaseUrl.isNullOrEmpty() || !releaseUrl.startsWith("https://")) {
                    throw GradleException(
                        "Release requires -Pessaid.apiBaseUrl=https://<host>; " +
                            "essaid.apiBaseUrl must be explicitly configured with an HTTPS URL."
                    )
                }
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.appauth)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
