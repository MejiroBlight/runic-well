pluginManagement {
    repositories {
        gradlePluginPortal()
        maven {
            name = "neoforged"
            url = uri("https://maven.neoforged.net/releases")
        }

    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

includeBuild("libs/mejiro-core") {
    dependencySubstitution {
        substitute(module("mejiroblight:mejiro_core")).using(project(":"))
    }
}
