// Standalone build for the Windows desktop app. Built with the root wrapper:
//   ./gradlew -p desktop run              (launch locally)
//   ./gradlew -p desktop packageMsi       (Windows installer)
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

rootProject.name = "MorphDesktop"
