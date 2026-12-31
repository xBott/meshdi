plugins {
    application
    id("com.gradleup.shadow") version "9.2.0"
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

dependencies {
    // Without a version, because it comes from the sources of this repository.
    implementation("me.bottdev:meshdi-moduleit-core")
    compileOnly("org.projectlombok:lombok:1.18.38")
}

application {
    mainClass = "me.bottdev.example.app.App"
}

tasks.shadowJar {
    mergeServiceFiles()
}
