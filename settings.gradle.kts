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
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.MuntashirAkon")
                includeGroup("com.github.MuntashirAkon.spake2-java")
            }
        }
    }
}
rootProject.name = "AuroraToolkit"
include(":app")

for (module in listOf("common", "server", "starter", "aidl", "api", "provider", "rish", "shared", "server-shared")) {
    include(":$module")
    project(":$module").projectDir = file("shizuku-next/$module")
}
