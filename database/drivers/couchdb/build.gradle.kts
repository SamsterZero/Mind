plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(project(":database:api"))
    implementation(project(":database:common"))
    testImplementation(libs.junit)
}
