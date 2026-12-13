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
        // The Google Home APIs SDK is not published: it is downloaded and unpacked into ~/.m2 (see docs/HOME_SDK.md).
        mavenLocal { content { includeModule("com.google.android.gms", "play-services-home"); includeModule("com.google.android.gms", "play-services-home-types") } }
    }
}

rootProject.name = "Cehome"
include(":app")
apply(from = "CeKit/ce-kit-settings.gradle.kts")
