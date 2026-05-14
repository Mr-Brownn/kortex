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

rootProject.name = "kortex"

include(
    ":kortex-core",
    ":kortex-providers",
    ":kortex-agents",
    ":kortex-rag",
    ":kortex-compose",
    ":kortex-local",
    ":sample-app"
)
