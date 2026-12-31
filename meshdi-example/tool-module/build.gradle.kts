plugins {
    id("me.bottdev.meshdi.module")
}

version = "0.0.1"

meshdi {
    id = "tool"
    apiVersion = "^1.0.0"
}

dependencies {
    moduleDependency(project(":root-module"))
    sharedLibrary("com.squareup.okhttp3:okhttp:5.0.0-alpha.12")
    // MeshDI itself brings a newer version. The two exclamation marks keep this one.
    sharedLibrary("me.bottdev:kern-struct:0.0.44-SNAPSHOT!!")
}
