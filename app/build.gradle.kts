
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.mysteriouszero.mind"

    compileSdk {
        version = release(37){
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.mysteriouszero.mind"
        minSdk = 29
        targetSdk = 37

        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // Configure R8 optimization when preparing a release build.
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":editor:core"))
    implementation(project(":editor:language-api"))
    implementation(project(":editor:language-runtime"))
    implementation(project(":editor:ui"))

    implementation(project(":database:api"))
    implementation(project(":database:common"))
    implementation(project(":database:runtime"))
    implementation(project(":database:drivers:sqlite"))
    implementation(project(":database:drivers:postgresql"))
    implementation(project(":database:drivers:mysql"))
    implementation(project(":database:drivers:mariadb"))
    implementation(project(":database:drivers:couchdb"))
    implementation(project(":database:drivers:clickhouse"))
    implementation(project(":database:drivers:redis"))
    implementation(project(":database:drivers:valkey"))
    implementation(project(":database:drivers:cassandra"))
    implementation(project(":database:drivers:scylladb"))
    implementation(project(":database:drivers:mongodb"))

    // Android core
    implementation(libs.androidx.core.ktx)

    // Compose BOM
    implementation(platform(libs.androidx.compose.bom))

    // Jetpack Compose
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    // Activity and lifecycle
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Unit testing
    testImplementation(libs.junit)
    testImplementation(libs.testcontainers)

    // Instrumented testing
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    // Debugging and Compose UI testing
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}