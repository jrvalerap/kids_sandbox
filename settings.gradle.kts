rootProject.name = "PetPal"

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":protocol")
include(":shared")
include(":composeApp")
include(":server")
include(":evals")
