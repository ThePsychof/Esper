pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Esper"
include(":app")

includeBuild("../nextlib") {
    dependencySubstitution {
        substitute(module("io.github.anilbeesetti:nextlib-media3ext"))
            .using(project(":media3ext"))
    }
}
