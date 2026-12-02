pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // COUI-Kit 0.0.1-alpha18+ 发布仓库
        maven {
            url = uri("https://jitpack.io")
            content { includeGroup("com.github.itoseo.coui-kit") }
        }
    }
}

rootProject.name = "pixez-miuix"
include(":shared")
include(":composeApp")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
