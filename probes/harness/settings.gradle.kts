// Milestone-1 probe harness: throwaway, never shipped. Archived or deleted at WBS WP5.4.
// The product app arrives in Milestone 2 at the repo root, not here.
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
rootProject.name = "companion-probe-harness"
include(":app")
