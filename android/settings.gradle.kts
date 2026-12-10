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
        // TeamNewPipe publishes NewPipeExtractor through JitPack. Keep this
        // extra repository scoped to that group only (see THIRD_PARTY.md).
        maven {
            url = uri("https://jitpack.io")
            content {
                // JitPack publishes the root artifact and its submodules under
                // com.github.TeamNewPipe.* (extractor, timeago-parser, ...).
                includeGroupByRegex("com\\.github\\.TeamNewPipe.*")
            }
        }
    }
}

rootProject.name = "Saaaveit"
include(":app")
