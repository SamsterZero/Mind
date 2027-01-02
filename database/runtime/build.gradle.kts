plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(project(":database:api"))
    api(project(":database:common"))
    api(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
