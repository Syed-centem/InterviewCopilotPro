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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "InterviewCopilotPro"

include(":app")
include(":core:model")
include(":core:common")
include(":core:ui")
include(":core:security")
include(":core:database")
include(":core:network")
include(":core:audio")
include(":core:ai")
include(":feature:teleprompter")
include(":feature:overlay")
include(":feature:vault")
include(":feature:history")
include(":feature:settings")
