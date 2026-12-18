pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Brandy"
include(":app")
include(":gles-ui")
val glesUiDir = providers.gradleProperty("glesComposeDir")
    .map { file(it) }
    .orElse(file("D:/.Resource/Project/UI/GlesCompose/gles-ui"))
    .get()
project(":gles-ui").projectDir = glesUiDir
