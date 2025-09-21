plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.serialization)
}

android {
    namespace = "com.example.secondwife"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.secondwife"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "AZURE_DI_ENDPOINT", "\"dummy_azure_endpoint\"")
        buildConfigField("String", "AZURE_DI_KEY", "\"dummy_azure_key\"")
        buildConfigField("String", "AZURE_SPEECH_REGION", "\"\"")
        buildConfigField("String", "AZURE_SPEECH_KEY", "\"\"")
        buildConfigField("boolean", "USE_MOCKS", "false")
buildConfigField("String", "BACKEND_API_URL", "\"https://secondwife-g9hkamd5bkdxdsgk.centralus-01.azurewebsites.net\"")
        buildConfigField("String", "AZURE_OPENAI_ENDPOINT", "\"https://vvin-openai.openai.azure.com\"")
        buildConfigField("String", "AZURE_OPENAI_KEY", "<put key here>")
        buildConfigField("String", "AZURE_OPENAI_DEPLOYMENT", "\"gpt-4-vvin\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1"
            )
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.azure.storage.blob)
    implementation(libs.azure.storage.common)
    implementation(libs.azure.core)
    implementation(libs.azure.identity)
    implementation(libs.coil.compose)
    implementation(libs.accompanist.permissions)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.okhttp)
    implementation(libs.androidx.compose.animation)
    implementation(libs.lottie.compose)
    implementation(libs.azure.speech)
    implementation(libs.azure.formrecognizer)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}