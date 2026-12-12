plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    // Package/applicationId follow the existing code package
    // (com.agentkantor). Final package identity is still an open
    // decision in docs/fitur-v1.md section 10 point 6 for Akun 1;
    // changing applicationId later means a different install identity.
    namespace = "com.agentkantor"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.agentkantor"
        // minSdk 23 is locked by ApiKeyStore.kt: KeyGenParameterSpec,
        // KeyProperties and AndroidKeyStore AES/GCM keys were added in
        // API 23 (Android 6.0). Below 23 the encrypted API-key store
        // cannot work as written. Current AndroidX libraries used here
        // also require API 23 as their floor.
        minSdk = 23
        // compile/target 36 (Android 16): the current stable target
        // required for new Play submissions/updates in 2026, and the
        // highest API level AGP 8.13.2 supports without warnings.
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    // Only dependencies actually used by the existing agent/ + ui/ code.
    val composeBom = platform("androidx.compose:compose-bom:2025.12.01")
    implementation(composeBom)

    // Jetpack Compose Material3 (ui/Theme.kt, TaskScreen, Components,
    // OtherScreens, AgentKantorApp). Compose ui/foundation/runtime are
    // pulled in transitively by material3 at BOM-managed versions.
    implementation("androidx.compose.material3:material3")
    // Icons.Filled.* used in ui/AgentKantorApp.kt and ui/Components.kt.
    implementation("androidx.compose.material:material-icons-extended")
    // @Preview in ui/AgentKantorApp.kt.
    implementation("androidx.compose.ui:ui-tooling-preview")

    // ComponentActivity + setContent in MainActivity.kt.
    implementation("androidx.activity:activity-compose:1.12.4")
    // viewModel() in MainActivity.kt; ViewModel/viewModelScope in
    // ui/AgentKantorViewModel.kt.
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")

    // Coroutines used by agent/ (GeminiClient, AgentOrchestrator) and
    // ui/AgentKantorViewModel.kt.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Unit tests only: app/src/test/.../AgentOrchestratorTest.kt (34 tests,
    // fake GeminiClient, no network, no real API key).
    testImplementation("junit:junit:4.13.2")
}
