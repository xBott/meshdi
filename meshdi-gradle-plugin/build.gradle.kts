plugins {
    `java-gradle-plugin`
}

// Published next to the other artifacts. The plugin marker gets the plugin id as its group.
group = "me.bottdev"

gradlePlugin {
    plugins.create("meshdiModule") {
        id = "me.bottdev.meshdi.module"
        implementationClass = "me.bottdev.meshdi.gradle.MeshdiModulePlugin"
        displayName = "MeshDI module"
        description = "Sets up a project that builds a MeshDI module."
    }
}

// The plugin runs on the JVM of Gradle, which can be older than the Java version of MeshDI.
// For the same reason it must not use classes of MeshDI or Kern.
tasks.compileJava {
    options.release = 17
}

tasks.processResources {
    val pluginVersion = project.version.toString()
    inputs.property("pluginVersion", pluginVersion)
    filesMatching("**/plugin.properties") { expand("version" to pluginVersion) }
}

// The artifacts that the plugin adds to a module. The tests put them into a Maven repository on disk.
val testArtifacts = mapOf(
    "meshdi-moduleit-api" to ":meshdi-moduleit:api",
    "meshdi-processor" to ":meshdi-processor",
    "meshdi-moduleit-processor" to ":meshdi-moduleit:processor",
).mapValues { (name, path) ->

    val configuration = configurations.create("testArtifact-$name") {
        isCanBeConsumed = false
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
            attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        }
    }
    dependencies.add(configuration.name, dependencies.project(path))
    configuration

}

dependencies {
    testImplementation(project(":meshdi-moduleit:core"))
}

class TestArtifact(
    @get:Input val name: String,
    @get:Classpath val files: FileCollection,
) : CommandLineArgumentProvider {

    override fun asArguments() = listOf("-Dmeshdi.test.artifact.$name=${files.asPath}")

}

tasks.withType<Test>().configureEach {
    testArtifacts.forEach { (name, files) -> jvmArgumentProviders.add(TestArtifact(name, files)) }
    systemProperty("meshdi.test.version", project.version.toString())
    // Keeps the Gradle user home of the test builds between runs.
    val testKitDirectory = layout.buildDirectory.dir("testkit").get().asFile.path
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dmeshdi.test.testkit=$testKitDirectory") })
}
