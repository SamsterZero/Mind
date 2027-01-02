pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Mind"
include(":app")
include(":editor:core")
include(":editor:language-api")
include(":editor:language-runtime")
include(":editor:ui")
include(":database:api")
include(":database:common")
include(":database:runtime")
include(":database:drivers:sqlite")
include(":database:drivers:postgresql")
include(":database:drivers:mysql")
include(":database:drivers:mariadb")
include(":database:drivers:couchdb")
include(":database:drivers:clickhouse")
include(":database:drivers:redis")
include(":database:drivers:valkey")
include(":database:drivers:cassandra")
include(":database:drivers:scylladb")
include(":database:drivers:mongodb")
