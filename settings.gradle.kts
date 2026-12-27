/*
 * The three parts of the project. "engine" holds the rules of money and knows nothing about screens. "app"
 * draws the shared screens for all platforms. "androidApp" is the thin shell that Android needs. The iPhone
 * shell lives in iosApp and is built by Xcode.
 */
rootProject.name = "cucer-bank"

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":engine", ":app", ":androidApp")
