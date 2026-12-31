plugins {
    id("me.bottdev.meshdi.module")
}

version = "0.0.1"

meshdi {
    id = "root"
    apiVersion = "^1.0.0"
    exports("me.bottdev.example.root")
