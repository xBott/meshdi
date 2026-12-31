plugins {
    `java-base`
}

// The projects of this repository have other names than the published artifacts. A rule in settings.gradle.kts would
// be the usual way, but Gradle ignores it for a build that also provides a plugin.
val localProjects = mapOf(
    "me.bottdev:meshdi-processor" to "me.bottdev.meshdi:meshdi-processor",
    "me.bottdev:meshdi-moduleit-api" to "me.bottdev.meshdi:api",
    "me.bottdev:meshdi-moduleit-core" to "me.bottdev.meshdi:core",
    "me.bottdev:meshdi-moduleit-processor" to "me.bottdev.meshdi:processor",
)

allprojects {
    configurations.configureEach {
        resolutionStrategy.dependencySubstitution {
            localProjects.forEach { (published, local) ->
                substitute(module(published)).using(module("$local:local"))
            }
        }
    }
}

// Where the runnable example is assembled. Override with -Pmeshdi.example.dir=/some/path
val exampleRunDir = providers.gradleProperty("meshdi.example.dir")
    .map { layout.projectDirectory.dir(it) }
    .orElse(layout.buildDirectory.dir("example-run"))

val hostJar = configurations.create("hostJar") { isCanBeConsumed = false }
val moduleJars = configurations.create("moduleJars") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    hostJar(project(path = ":app", configuration = "shadow"))
    moduleJars(project(":root-module"))
    moduleJars(project(":tool-module"))
}

val assembleExample = tasks.register<Copy>("assembleExample") {
    group = "meshdi"
    description = "Assembles the runnable example (host jar plus module jars) into build/example-run."
    into(exampleRunDir)
    from(hostJar) { rename { "app.jar" } }
    // Without the version, so that a new version of a module replaces the old jar.
    from(moduleJars) {
        into("modules")
        rename("(.*-module)-.*\\.jar", "$1.jar")
    }
}

tasks.register<JavaExec>("runExample") {
    group = "meshdi"
    description = "Assembles the example and runs it from build/example-run."
    dependsOn(assembleExample)
    classpath(exampleRunDir.map { it.file("app.jar") })
    mainClass = "me.bottdev.example.app.App"
    workingDir(exampleRunDir)
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
}

tasks.register<Delete>("cleanExample") {
    group = "meshdi"
    description = "Deletes build/example-run (or -Pmeshdi.example.dir), including the libraries the example downloaded."
    delete(exampleRunDir)
}
