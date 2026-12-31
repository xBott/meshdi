// A build of its own, so that the modules can apply the MeshDI plugin like any other project.
// Both the plugin and the libraries come from the sources of this repository. Nothing has to be published.
pluginManagement {
    includeBuild("..")
    repositories {
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Only Kern comes from here, so a published version of MeshDI is never used by mistake.
    repositories {
        mavenCentral()
        maven("https://reposlite.nimbra.net/releases") {
            content { includeModuleByRegex("me\\.bottdev", "kern-.*") }
        }
        maven("https://reposlite.nimbra.net/snapshots") {
            content { includeModuleByRegex("me\\.bottdev", "kern-.*") }
        }
    }
}

rootProject.name = "meshdi-example"

// Also use the libraries of this repository. The build script of the example maps their names.
includeBuild("..")

include("app")
include("root-module")
include("tool-module")
