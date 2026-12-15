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
        // Robolectric's Android runtimes (~100 MB each), when another app's build already downloaded them.
        mavenLocal { content { includeModule("org.robolectric", "android-all-instrumented") } }
    }
}
rootProject.name = "morning"
include(":app")
