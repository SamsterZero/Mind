plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.mysteriouszero.mind.database.drivers.sqlite"

    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":database:api"))
    implementation(project(":database:common"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
