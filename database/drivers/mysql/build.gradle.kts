plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(project(":database:api"))
    implementation(project(":database:common"))
    api(project(":database:runtime"))
    implementation(project(":database:drivers:mariadb"))
    implementation(libs.mariadb.jdbc)
    testImplementation(libs.junit)
}
