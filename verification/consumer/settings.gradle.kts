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
        exclusiveContent {
            forRepository { maven { url = uri("../../build/verification-repo") } }
            filter { includeGroup("com.tony.coreui") }
        }
        google()
        mavenCentral()
    }
}
rootProject.name = "coreui-consumer"
