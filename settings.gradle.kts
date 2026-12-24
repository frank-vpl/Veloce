/**
 * Gradle settings: plugin/dependency repositories and the
 * single :app module. Repositories are declared here only
 * (FAIL_ON_PROJECT_REPOS), never in module build scripts.
 */
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Veloce"
include(":app")
