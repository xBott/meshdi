import io.github.klahap.dotenv.DotEnvBuilder
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent

plugins {
    java
    id("io.github.klahap.dotenv") version "1.1.3"
    id("maven-publish")
}

val rootEnvVars = DotEnvBuilder.dotEnv {
    addFileIfExists("$rootDir/.env")
}

fun credential(name: String): String? =
    (rootEnvVars[name] ?: providers.environmentVariable(name).orNull)?.takeIf { it.isNotBlank() }

val repoUsername = credential("REPO_USERNAME")
val repoPassword = credential("REPO_PASSWORD")
val signingKey = credential("SIGNING_KEY")
val signingPassword = credential("SIGNING_PASSWORD")
val nextVersion = "0.2.0-SNAPSHOT"

allprojects {

    project.group = "me.bottdev.meshdi"
    project.version = providers.gradleProperty("releaseVersion").getOrElse(nextVersion)

    repositories {
        mavenCentral()
        maven {
            name = "reposliteNimbraReleases"
            url = uri("https://reposlite.nimbra.net/releases")
            content { includeGroup("me.bottdev") }
        }
    }

}

// Test options, set with -P on the command line:
//   -Ptest.verbose   log every test and its standard output, not only failures
//   -Ptest.failFast  stop a test task at the first failing test
val testVerbose = providers.gradleProperty("test.verbose").isPresent
val testFailFast = providers.gradleProperty("test.failFast").isPresent

/// Test classes whose name ends with this suffix run in `integrationTest`, every other class in `unitTest`.
val integrationTestPattern = "**/*IntegrationTest*"

/// Runs inside Gradle, so it does not get the Java 25 dependencies of the other projects.
val gradlePluginProject = ":meshdi-gradle-plugin"

subprojects {

    apply(plugin = "java-library")
    apply(plugin = "maven-publish")
    apply(plugin = "signing")

    java {
        toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        failFast = testFailFast
        testLogging {
            events(TestLogEvent.FAILED, TestLogEvent.SKIPPED)
            if (testVerbose) {
                events(TestLogEvent.PASSED, TestLogEvent.STANDARD_OUT, TestLogEvent.STANDARD_ERROR)
            }
            exceptionFormat = TestExceptionFormat.FULL
            showCauses = true
            showStackTraces = true
        }
    }

    val testSourceSet = the<SourceSetContainer>()["test"]

    tasks.register<Test>("unitTest") {
        description = "Runs the unit tests: every test class except *IntegrationTest."
        group = "verification"
        testClassesDirs = testSourceSet.output.classesDirs
        classpath = testSourceSet.runtimeClasspath
        exclude(integrationTestPattern)
    }

    tasks.register<Test>("integrationTest") {
        description = "Runs the integration tests: test classes named *IntegrationTest."
        group = "verification"
        testClassesDirs = testSourceSet.output.classesDirs
        classpath = testSourceSet.runtimeClasspath
        include(integrationTestPattern)
        mustRunAfter("unitTest")
    }

    dependencies {

        testImplementation(platform(rootProject.libs.junit.bom))
        testImplementation(rootProject.libs.junit.jupiter)
        testImplementation(rootProject.libs.mockito.core)
        testImplementation(rootProject.libs.mockito.junit.jupiter)
        testImplementation(rootProject.libs.assertj.core)
        testRuntimeOnly("org.junit.platform:junit-platform-launcher")

        compileOnly(rootProject.libs.lombok)
        annotationProcessor(rootProject.libs.lombok)

        if (project.path != gradlePluginProject) {
            "api"(rootProject.libs.bundles.kern.default)
        }

    }

    if (!project.path.startsWith(":meshdi-example")) {

        java {
            withSourcesJar()
            withJavadocJar()
        }

        tasks.withType<Javadoc>().configureEach {
            (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:all,-missing", "-quiet")
        }

        val hasCredentials = repoUsername != null && repoPassword != null
        val checkCredentials = tasks.register("checkCredentials") {
            doLast {
                if (!hasCredentials) throw GradleException(
                    "Publishing needs REPO_USERNAME and REPO_PASSWORD, set in .env or as environment variables"
                )
            }
        }
        tasks.withType<PublishToMavenRepository>().configureEach { dependsOn(checkCredentials) }

        if (childProjects.isNotEmpty()) {
            tasks.withType<AbstractPublishToMaven>().configureEach { enabled = false }
        }

        publishing {
            repositories {
                maven {

                    name = project.name
                    url = if (version.toString().endsWith("-SNAPSHOT"))
                        uri("https://reposlite.nimbra.net/snapshots")
                    else
                        uri("https://reposlite.nimbra.net/releases")

                    credentials {
                        username = repoUsername
                        password = repoPassword
                    }

                    authentication {
                        create<BasicAuthentication>("basic")
                    }
                }
            }

            publications {
                // The java-gradle-plugin plugin creates the publications of the Gradle plugin itself.
                if (project.path != gradlePluginProject) create<MavenPublication>("maven") {
                    groupId = "me.bottdev"
                    artifactId = project.path.substring(1).replace(":", "-")
                    version = "${project.version}"
                    from(components["java"])
                }

                withType<MavenPublication>().configureEach {
                    pom {
                        licenses {
                            license {
                                name = "Apache-2.0"
                                url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                            }
                        }
                    }

                }
            }
        }

        if (signingKey != null && !version.toString().endsWith("-SNAPSHOT")) {
            configure<SigningExtension> {
                useInMemoryPgpKeys(signingKey, signingPassword)
                sign(publishing.publications)
            }
        }

    }

    tasks.withType<Jar>().configureEach {
        from(rootProject.file("LICENSE")) { into("META-INF") }
    }

}

// ---------------------------------------------------------------------------
// Convenience tasks. Run `./gradlew tasks --group meshdi` to list them.
// ---------------------------------------------------------------------------

val coreProjects = listOf(":meshdi-api", ":meshdi-core", ":meshdi-processor")
val moduleitProjects = listOf(":meshdi-moduleit:api", ":meshdi-moduleit:core", ":meshdi-moduleit:processor")
val libraryProjects = coreProjects + moduleitProjects + gradlePluginProject
val exampleModuleProjects = listOf(":meshdi-example:root-module", ":meshdi-example:tool-module")

fun tasksOf(projects: List<String>, task: String) = projects.map { "$it:$task" }

/// Registers a task that runs the given test tasks and merges their results into
/// build/reports/tests/<name>/index.html, also when a test fails.
fun registerTestGroup(name: String, description: String, testTasks: List<String>) {
    val report = tasks.register<TestReport>("${name}Report") {
        this.description = "Merges the results of $name into build/reports/tests/$name."
        destinationDirectory = layout.buildDirectory.dir("reports/tests/$name")
        testTasks.forEach { path ->
            val projectPath = path.substringBeforeLast(":")
            val taskName = path.substringAfterLast(":")
            // The directory, not the task output: a task dependency would skip the report when a test fails.
            testResults.from(project(projectPath).layout.buildDirectory.dir("test-results/$taskName/binary"))
        }
    }
    tasks.register(name) {
        group = "meshdi"
        this.description = description
        dependsOn(testTasks)
        finalizedBy(report)
    }
    // A failed test task stops the group task from running, and with it the group's finalizer.
    // When the group was asked for, the test tasks themselves trigger the report, so it is written on failure too.
    if (gradle.startParameter.taskNames.any { it == name || it == ":$name" }) {
        testTasks.forEach { path ->
            project(path.substringBeforeLast(":")).tasks.named(path.substringAfterLast(":")) { finalizedBy(report) }
        }
    }
}

registerTestGroup(
    "testAll",
    "Runs every library test and writes one merged report.",
    tasksOf(libraryProjects, "test")
)
registerTestGroup(
    "testCore",
    "Runs the tests of meshdi-api, meshdi-core and meshdi-processor.",
    tasksOf(coreProjects, "test")
)
registerTestGroup(
    "testModuleit",
    "Runs the tests of the meshdi-moduleit projects.",
    tasksOf(moduleitProjects, "test")
)
registerTestGroup(
    "testUnit",
    "Runs only the unit tests of every library (fast feedback loop).",
    tasksOf(libraryProjects, "unitTest")
)
registerTestGroup(
    "testIntegration",
    "Runs only the integration tests of every library (real module jars, fake Maven repositories).",
    tasksOf(libraryProjects, "integrationTest")
)

tasks.register("quickCheck") {
    group = "meshdi"
    description = "Compiles everything, examples included, and runs the unit tests. No Javadoc, no jars."
    dependsOn(tasksOf(libraryProjects + exampleModuleProjects + ":meshdi-example:app", "testClasses"))
    dependsOn(tasksOf(libraryProjects, "unitTest"))
}

tasks.register("buildLibs") {
    group = "meshdi"
    description = "Builds the library projects (jars, sources, Javadoc) and runs all their tests. Skips the examples."
    dependsOn(tasksOf(libraryProjects, "build"))
}

tasks.register("fastBuild") {
    group = "meshdi"
    description = "Builds the library jars and runs all tests, without sources and Javadoc jars."
    dependsOn(tasksOf(libraryProjects, "jar"))
    dependsOn(tasksOf(libraryProjects, "test"))
}

tasks.register("publishLibsLocal") {
    group = "meshdi"
    description = "Publishes the library projects to the local Maven repository (~/.m2) for use in other builds."
    dependsOn(tasksOf(libraryProjects, "publishToMavenLocal"))
}

tasks.register("assembleExample") {
    group = "meshdi"
    description = "Assembles the runnable example (host jar plus module jars) into build/example-run."
    dependsOn(tasksOf(listOf(":meshdi-example:app") + exampleModuleProjects, "copyJar"))
}

tasks.register("runExample") {
    group = "meshdi"
    description = "Assembles the example and runs it from build/example-run."
    dependsOn(":meshdi-example:app:runExample")
}

val exampleRunDir: Any = providers.gradleProperty("meshdi.example.dir").orNull
    ?.let { file(it) }
    ?: layout.buildDirectory.dir("example-run")

tasks.register<Delete>("cleanExample") {
    group = "meshdi"
    description = "Deletes build/example-run (or -Pmeshdi.example.dir), including the libraries the example downloaded."
    delete(exampleRunDir)
}
