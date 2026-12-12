pluginManagement {
    repositories {
        google {
            content {
                // Bare groups must be included explicitly: the regexes
                // below require a sub-package (e.g. "com.android.tools"),
                // so they do NOT match the plain "com.android" group.
                // AGP 8.13.2 depends on com.android:signflinger and
                // com.android:zipflinger from that bare group; without
                // includeGroup("com.android") google() is never queried
                // for them and plugin resolution fails (CI run #24).
                // The same bare-group gap is closed for com.google and
                // androidx so a future bare-group artifact cannot hit
                // the identical failure.
                includeGroup("com.android")
                includeGroupByRegex("com\\.android\\..*")
                includeGroup("com.google")
                includeGroupByRegex("com\\.google\\..*")
                includeGroup("androidx")
                includeGroupByRegex("androidx\\..*")
            }
        }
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

rootProject.name = "AgentKantor"
include(":app")
