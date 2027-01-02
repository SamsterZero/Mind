plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":editor:core"))
    implementation(project(":editor:language-api"))
    testImplementation(libs.junit)
}
