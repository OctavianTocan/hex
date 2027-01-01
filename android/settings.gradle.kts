pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
    plugins { id("com.android.dynamic-feature") version "8.10.1" }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Hex"
include(":app")

// Normal app/own builds never configure feature modules. A staged, explicit
// starter bundle uses the same base application ID and its native-only splits.
if (providers.gradleProperty("ownFeatureStarter").orNull == "true") {
    listOf("speech_core","speech_extra","freya","voice","local_language","annotation").forEach { group ->
        include(":$group")
        project(":$group").projectDir = file("features/$group")
    }
}
