pluginManagement {
    includeBuild("build-logic")
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        maven {
            name = "oap"
            url = uri("https://maven.xenoss.net/repository/oap-maven/")
        }
    }
}

rootProject.name = "oap-account"

include(":oap-account-api")
include(":oap-account-social")
include(":oap-account")
include(":oap-account-test")
