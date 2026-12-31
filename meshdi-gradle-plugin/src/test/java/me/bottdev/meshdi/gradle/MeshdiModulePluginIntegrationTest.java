package me.bottdev.meshdi.gradle;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;

/// Runs real Gradle builds that apply the plugin, with the MeshDI artifacts of this build and without a network.
///
/// The build has the modules `greeter` and `welcome`, and `welcome` uses `greeter`.
class MeshdiModulePluginIntegrationTest {

    private static final String VERSION = System.getProperty("meshdi.test.version");

    private static final String PLUGIN = """
            plugins { id("me.bottdev.meshdi.module") }
            """;

    @TempDir
    static Path repositoryDirectory;

    static TestMavenRepository repository;

    @TempDir
    Path project;

    @BeforeAll
    static void createRepository() throws IOException {
        repository = new TestMavenRepository(repositoryDirectory);
        repository.addMeshdi(VERSION);
        repository.addMeshdi("0.2.0");
        repository.addJar("com.example", "clock", "0.3.0",
                Map.of("META-INF/meshdi-module", "format=1\nid=clock\nversion=0.3.0\napiVersion=*\n"));
        repository.addJar("com.example", "other-clock", "1.0.0",
                Map.of("META-INF/meshdi-module", "format=1\nid=clock\nversion=1.0.0\napiVersion=*\n"));
        repository.addJar("com.example", "plain", "1.0.0", Map.of("plain.txt", "not a module"));
        repository.addJar("com.example", "plain", "2.0.0", Map.of("plain.txt", "not a module"));
        repository.addJar("com.example", "json", "1.5.0", Map.of("json.txt", ""));
        repository.addJar("com.example", "text", "3.0.0", Map.of("text.txt", ""));
        repository.addVersionList("com.example", "plain", "1.0.0", "2.0.0");
        repository.addLibrary("com.example", "upper", "1.0.0", "shared");
        repository.addLibrary("com.example", "lower", "1.0.0", "isolated");
        repository.addPlatform("com.example", "platform", "1.0.0", "json", "1.5.0");
    }

    @BeforeEach
    void createProject() throws IOException {
        write("settings.gradle.kts", """
                dependencyResolutionManagement {
                    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
                    repositories { maven(uri("%s")) }
                }
                rootProject.name = "test"
                include("greeter", "welcome")
                """.formatted(repository.directory().toUri()));

        write("greeter/build.gradle.kts", PLUGIN + "version = \"1.2.0\"");
        write("greeter/src/main/java/com/example/greeter/Greeter.java", """
                package com.example.greeter;

                import me.bottdev.meshdi.api.annotations.Component;
                import me.bottdev.meshdi.moduleit.api.annotations.Module;

                @Component
                @Module(id = "greeter", exports = "com.example.greeter")
                public class Greeter {
                    public String greet() { return "Hello"; }
                }
                """);

        write("welcome/build.gradle.kts", welcomeBuild("moduleDependency(project(\":greeter\"))"));
        writeWelcome("");
    }

    private static String welcomeBuild(String dependencies) {
        return PLUGIN + """
                version = "1.0.0"
                dependencies {
                    %s
                }
                """.formatted(dependencies);
    }

    /// @param moduleOptions more options of `@Module`, each one after a comma
    private void writeWelcome(String moduleOptions) throws IOException {
        write("welcome/src/main/java/com/example/welcome/Welcome.java", """
                package com.example.welcome;

                import com.example.greeter.Greeter;
                import me.bottdev.kern.dependency.DependencyLink;
                import me.bottdev.meshdi.api.BeanRelation;
                import me.bottdev.meshdi.api.InitializationStrategy;
                import me.bottdev.meshdi.api.annotations.Component;
                import me.bottdev.meshdi.api.annotations.Dependency;
                import me.bottdev.meshdi.moduleit.api.annotations.DependsOn;
                import me.bottdev.meshdi.moduleit.api.annotations.Module;

                @Component(init = InitializationStrategy.EAGER)
                @Module(id = "welcome"%s)
                public class Welcome {
                    public Welcome(@Dependency(relation = BeanRelation.EXTERNAL) Greeter greeter) {
                        System.setProperty("meshdi.test.greeting", greeter.greet());
                    }
                }
                """.formatted(moduleOptions));
    }

    /// Replaces `Welcome` with a module that uses no other class.
    private void writeStandaloneWelcome() throws IOException {
        write("welcome/src/main/java/com/example/welcome/Welcome.java", """
                package com.example.welcome;

                @me.bottdev.meshdi.moduleit.api.annotations.Module(id = "welcome")
                public class Welcome {}
                """);
    }

    private void write(String file, String content) throws IOException {
        Path path = project.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    private GradleRunner gradle(String... arguments) {
        List<String> all = new ArrayList<>(List.of(arguments));
        all.addAll(List.of("--offline", "--configuration-cache", "--stacktrace"));
        return GradleRunner.create()
                .withProjectDir(project.toFile())
                .withTestKitDir(new File(System.getProperty("meshdi.test.testkit")))
                .withPluginClasspath()
                .withArguments(all);
    }

    private Path jar(String module, String version) {
        return project.resolve(module + "/build/libs/" + module + "-" + version + ".jar");
    }

    private Properties descriptor(String module, String version) throws IOException {
        Properties descriptor = new Properties();
        try (ZipFile zip = new ZipFile(jar(module, version).toFile());
             InputStream in = zip.getInputStream(zip.getEntry("META-INF/meshdi-module"))) {
            descriptor.load(in);
        }
        return descriptor;
    }

    @Test
    @DisplayName("modules get their version and dependencies from the build, and start in a real module manager")
    void buildsModulesThatStart() throws Exception {
        gradle("jar").build();

        assertThat(descriptor("greeter", "1.2.0")).containsEntry("id", "greeter").containsEntry("version", "1.2.0");
        assertThat(descriptor("welcome", "1.0.0"))
                .containsEntry("version", "1.0.0")
                .containsEntry("dependencies.0.id", "greeter")
                .containsEntry("dependencies.0.version", "^1.2.0")
                .containsEntry("dependencies.0.link", "REQUIRED")
                .containsEntry("dependencies.0.order", "AFTER")
                .doesNotContainKey("dependencies.1.id");

        Path modules = Files.createDirectory(project.resolve("modules"));
        Files.copy(jar("greeter", "1.2.0"), modules.resolve("greeter.jar"));
        Files.copy(jar("welcome", "1.0.0"), modules.resolve("welcome.jar"));
        System.clearProperty("meshdi.test.greeting");

        assertThat(TestModuleHost.start(modules, project.resolve("libraries"), repository.directory()))
                .containsExactlyInAnyOrder("greeter STARTED", "welcome STARTED");
        assertThat(System.getProperty("meshdi.test.greeting")).isEqualTo("Hello");
    }

    @Test
    @DisplayName("a second build is up to date and reuses the configuration cache, a new module version is noticed")
    void isIncremental() throws IOException {
        gradle("jar").build();

        BuildResult second = gradle("jar").build();

        assertThat(second.getOutput()).contains("Reusing configuration cache");
        assertThat(second.task(":welcome:moduleBuildInfo").getOutcome()).isEqualTo(TaskOutcome.UP_TO_DATE);
        assertThat(second.task(":welcome:compileJava").getOutcome()).isEqualTo(TaskOutcome.UP_TO_DATE);

        write("greeter/build.gradle.kts", PLUGIN + "version = \"1.3.0\"");
        gradle("jar").build();

        assertThat(descriptor("welcome", "1.0.0")).containsEntry("dependencies.0.version", "^1.3.0");
    }

    @Test
    @DisplayName("a published module can be a dependency, and @DependsOn replaces the values of the build")
    void publishedModuleAndOverride() throws IOException {
        write("welcome/build.gradle.kts", welcomeBuild("""
                moduleDependency(project(":greeter"))
                    moduleDependency("com.example:clock:0.3.0")
                """));
        writeWelcome(", dependencies = @DependsOn(id = \"greeter\", version = \">=1.0.0\", link = DependencyLink.OPTIONAL)");

        gradle(":welcome:jar").build();

        assertThat(descriptor("welcome", "1.0.0"))
                .containsEntry("dependencies.0.id", "greeter")
                .containsEntry("dependencies.0.version", ">=1.0.0")
                .containsEntry("dependencies.0.link", "OPTIONAL")
                .containsEntry("dependencies.1.id", "clock")
                .containsEntry("dependencies.1.version", "^0.3.0")
                .doesNotContainKey("dependencies.2.id");
    }

    @Test
    @DisplayName("apiVersion and dependsOn follow the version of the project, so a module needs no constants")
    void moduleSettings() throws IOException {
        writeStandaloneWelcome();
        write("welcome/build.gradle.kts", PLUGIN + """
                version = providers.gradleProperty("moduleVersion").get()
                meshdi {
                    apiVersion = "=${project.version}"
                    dependsOn("internal", project.version)
                }
                """);

        for (String version : List.of("1.0.0", "1.1.0-SNAPSHOT")) {
            gradle(":welcome:jar", "-PmoduleVersion=" + version).build();

            assertThat(descriptor("welcome", version))
                    .containsEntry("version", version)
                    .containsEntry("apiVersion", "=" + version)
                    .containsEntry("dependencies.0.id", "internal")
                    .containsEntry("dependencies.0.version", version)
                    .containsEntry("dependencies.0.link", "REQUIRED")
                    .containsEntry("dependencies.0.order", "AFTER");
        }
        assertThat(gradle(":welcome:jar", "-PmoduleVersion=1.1.0-SNAPSHOT").build().getOutput())
                .contains("Reusing configuration cache");
    }

    @Test
    @DisplayName("a module that is described only in the build script starts in a real module manager")
    void moduleWithoutAnnotationValues() throws Exception {
        String greeter = Files.readString(project.resolve("greeter/src/main/java/com/example/greeter/Greeter.java"));
        write("greeter/src/main/java/com/example/greeter/Greeter.java",
                greeter.replaceAll("@Module\\(.*\\)", "@Module"));
        write("greeter/build.gradle.kts", PLUGIN + """
                version = "1.2.0"
                meshdi {
                    id = "greeter"
                    moduleVersion = "1.5.0"
                    exports("com.example.greeter")
                }
                """);
        gradle("jar").build();

        assertThat(descriptor("greeter", "1.2.0"))
                .containsEntry("id", "greeter")
                .containsEntry("version", "1.5.0")
                .containsEntry("exports.0", "com.example.greeter");
        assertThat(descriptor("welcome", "1.0.0")).containsEntry("dependencies.0.version", "^1.5.0");

        Path modules = Files.createDirectory(project.resolve("modules"));
        Files.copy(jar("greeter", "1.2.0"), modules.resolve("greeter.jar"));
        Files.copy(jar("welcome", "1.0.0"), modules.resolve("welcome.jar"));
        assertThat(TestModuleHost.start(modules, project.resolve("libraries"), repository.directory()))
                .containsExactlyInAnyOrder("greeter STARTED", "welcome STARTED");
    }

    @Test
    @DisplayName("a module that is described only in @Module keeps its values with the plugin")
    void moduleWithAnnotationValuesOnly() throws IOException {
        write("greeter/build.gradle.kts", PLUGIN);
        Path source = project.resolve("greeter/src/main/java/com/example/greeter/Greeter.java");
        write("greeter/src/main/java/com/example/greeter/Greeter.java", Files.readString(source).replaceAll(
                "@Module\\(.*\\)", """
                        @Module(id = "greeter", version = "1.2.0", apiVersion = "^2.0.0", exports = "com.example.greeter",
                                dependencies = @me.bottdev.meshdi.moduleit.api.annotations.DependsOn(id = "internal"))
                        """));

        gradle(":greeter:jar").build();

        Properties descriptor = new Properties();
        try (var zip = new java.util.zip.ZipFile(project.resolve("greeter/build/libs/greeter.jar").toFile());
             var in = zip.getInputStream(zip.getEntry("META-INF/meshdi-module"))) {
            descriptor.load(in);
        }
        assertThat(descriptor)
                .containsEntry("id", "greeter")
                .containsEntry("version", "1.2.0")
                .containsEntry("apiVersion", "^2.0.0")
                .containsEntry("exports.0", "com.example.greeter")
                .containsEntry("dependencies.0.id", "internal")
                .doesNotContainKey("dependencies.1.id");
    }

    @Test
    @DisplayName("dependsOn changes the entry of a moduleDependency, also in a Groovy build script")
    void dependsOnReplacesModuleDependency() throws IOException {
        Files.delete(project.resolve("welcome/build.gradle.kts"));
        write("welcome/build.gradle", """
                import me.bottdev.meshdi.gradle.DependencyLink
                import me.bottdev.meshdi.gradle.DependOrder

                plugins { id 'me.bottdev.meshdi.module' }

                version = '1.0.0'

                dependencies {
                    moduleDependency project(':greeter')
                }

                meshdi {
                    id = 'welcome'
                    exports 'com.example.welcome', 'com.example.welcome.api'
                    apiVersion = '^2.0.0'
                    dependsOn 'greeter', '>=1.0.0', DependencyLink.OPTIONAL
                    dependsOn 'internal', project.version, DependencyLink.REQUIRED, DependOrder.BEFORE
                    dependsOn 'other'
                }
                """);

        gradle(":welcome:jar").build();

        assertThat(descriptor("welcome", "1.0.0"))
                .containsEntry("exports.0", "com.example.welcome")
                .containsEntry("exports.1", "com.example.welcome.api")
                .containsEntry("apiVersion", "^2.0.0")
                .containsEntry("dependencies.0.id", "greeter")
                .containsEntry("dependencies.0.version", ">=1.0.0")
                .containsEntry("dependencies.0.link", "OPTIONAL")
                .containsEntry("dependencies.1.id", "internal")
                .containsEntry("dependencies.1.version", "1.0.0")
                .containsEntry("dependencies.1.order", "BEFORE")
                .containsEntry("dependencies.2.id", "other")
                .containsEntry("dependencies.2.version", "*")
                .doesNotContainKey("dependencies.3.id");
    }

    @Test
    @DisplayName("mistakes in the meshdi block fail the build")
    void invalidModuleSettings() throws IOException {
        writeStandaloneWelcome();

        assertMeshdiBlockFails("dependsOn(\"internal\", version)", "For the version of the project use project.version");
        assertMeshdiBlockFails("apiVersion = \"=$version\"", "Module api version range has incorrect format");
        assertMeshdiBlockFails("dependsOn(\"internal\"); dependsOn(\"internal\")", "more than one dependsOn");
        assertMeshdiBlockFails("dependsOn(\"welcome\")", "depends on a module with the same id");
        assertMeshdiBlockFails("id = \"other\"", "in @Module, but \"other\" in the build");
        for (String option : List.of("apiVersion = \"*\"", "id = \"welcome\"", "exports(\"com.example\")")) {
            assertMeshdiBlockFails("version = \"0.2.0\"; " + option, "need MeshDI 0.3.0 or newer");
        }
    }

    private void assertMeshdiBlockFails(String content, String message) throws IOException {
        write("welcome/build.gradle.kts", welcomeBuild("") + "meshdi { " + content + " }");
        assertThat(gradle(":welcome:jar").buildAndFail().getOutput()).contains(message);
    }

    @Test
    @DisplayName("a dependency that is not a module fails the build and is named")
    void notAModule() throws IOException {
        writeStandaloneWelcome();
        write("welcome/build.gradle.kts", welcomeBuild("moduleDependency(\"com.example:plain:1.0.0\")"));

        assertThat(gradle(":welcome:jar").buildAndFail().getOutput())
                .contains("Module dependency com.example:plain:1.0.0 is not a MeshDI module");
    }

    @Test
    @DisplayName("two dependencies with the same module id fail the build")
    void sameModuleIdTwice() throws IOException {
        writeStandaloneWelcome();
        write("welcome/build.gradle.kts", welcomeBuild("""
                moduleDependency("com.example:clock:0.3.0")
                    moduleDependency("com.example:other-clock:1.0.0")
                """));

        assertThat(gradle(":welcome:jar").buildAndFail().getOutput())
                .contains("com.example:clock:0.3.0", "com.example:other-clock:1.0.0", "have the same module id \"clock\"");
    }

    @Test
    @DisplayName("library, sharedLibrary and isolatedLibrary become libraries of the module")
    void libraries() throws IOException {
        writeStandaloneWelcome();
        write("gradle/libs.versions.toml", """
                [libraries]
                text = "com.example:text:3.0.0"
                """);
        write("welcome/build.gradle.kts", "import me.bottdev.meshdi.gradle.LibraryScope\n" + welcomeBuild("""
                library("com.example:clock:0.3.0")
                    library(libs.text, LibraryScope.ISOLATED)
                    sharedLibrary(platform("com.example:platform:1.0.0"))
                    sharedLibrary("com.example:json")
                    isolatedLibrary("com.example:plain:1.+")
                """));

        gradle(":welcome:jar").build();

        assertThat(descriptor("welcome", "1.0.0"))
                .containsEntry("libraries.0.coordinate", "com.example:clock:0.3.0")
                .containsEntry("libraries.0.scope", "SHARED")
                .containsEntry("libraries.1.coordinate", "com.example:json:1.5.0")
                .containsEntry("libraries.1.scope", "SHARED")
                .containsEntry("libraries.2.coordinate", "com.example:plain:1.0.0")
                .containsEntry("libraries.2.scope", "ISOLATED")
                .containsEntry("libraries.3.coordinate", "com.example:text:3.0.0")
                .containsEntry("libraries.3.scope", "ISOLATED")
                .doesNotContainKey("libraries.4.coordinate");
        assertThat(gradle(":welcome:jar").build().getOutput()).contains("Reusing configuration cache");
    }

    @Test
    @DisplayName("a library gets the version that the module is compiled with")
    void libraryVersionOfTheCompileClasspath() throws IOException {
        writeStandaloneWelcome();
        write("welcome/build.gradle.kts", welcomeBuild("""
                sharedLibrary("com.example:plain:1.0.0")
                    compileOnly("com.example:plain:2.0.0")
                """));

        gradle(":welcome:jar").build();

        assertThat(descriptor("welcome", "1.0.0")).containsEntry("libraries.0.coordinate", "com.example:plain:2.0.0");
    }

    @Test
    @DisplayName("a Groovy build script can use all three forms")
    void groovy() throws IOException {
        writeStandaloneWelcome();
        Files.delete(project.resolve("welcome/build.gradle.kts"));
        write("welcome/build.gradle", """
                import me.bottdev.meshdi.gradle.LibraryScope

                plugins { id 'me.bottdev.meshdi.module' }

                version = '1.0.0'

                dependencies {
                    library 'com.example:clock:0.3.0'
                    library('com.example:json:1.5.0', LibraryScope.ISOLATED)
                    sharedLibrary 'com.example:plain:1.0.0'
                    isolatedLibrary 'com.example:text:3.0.0'
                }
                """);

        gradle(":welcome:jar").build();

        assertThat(descriptor("welcome", "1.0.0"))
                .containsEntry("libraries.0.coordinate", "com.example:clock:0.3.0")
                .containsEntry("libraries.0.scope", "SHARED")
                .containsEntry("libraries.1.coordinate", "com.example:json:1.5.0")
                .containsEntry("libraries.1.scope", "ISOLATED")
                .containsEntry("libraries.2.scope", "SHARED")
                .containsEntry("libraries.3.scope", "ISOLATED");
    }

    @Test
    @DisplayName("the application loads a shared and an isolated library of a module")
    void librariesAtRunTime() throws Exception {
        write("welcome/src/main/java/com/example/welcome/Welcome.java", """
                package com.example.welcome;

                import me.bottdev.meshdi.api.InitializationStrategy;
                import me.bottdev.meshdi.api.annotations.Component;
                import me.bottdev.meshdi.moduleit.api.annotations.Module;

                @Component(init = InitializationStrategy.EAGER)
                @Module(id = "welcome")
                public class Welcome {
                    public Welcome() {
                        System.setProperty("meshdi.test.libraries", library.Upper.text() + " " + library.Lower.text());
                    }
                }
                """);
        write("welcome/build.gradle.kts", welcomeBuild("""
                sharedLibrary("com.example:upper:1.0.0")
                    isolatedLibrary("com.example:lower:1.0.0")
                """));
        gradle(":welcome:jar").build();
        Path modules = Files.createDirectory(project.resolve("modules"));
        Files.copy(jar("welcome", "1.0.0"), modules.resolve("welcome.jar"));
        System.clearProperty("meshdi.test.libraries");

        assertThat(TestModuleHost.start(modules, project.resolve("libraries"), repository.directory()))
                .containsExactly("welcome STARTED");
        assertThat(System.getProperty("meshdi.test.libraries")).isEqualTo("shared isolated");
    }

    @Test
    @DisplayName("isolated libraries bring the https repositories of the build, without credentials")
    void repositories() throws IOException {
        writeStandaloneWelcome();
        write("settings.gradle.kts", Files.readString(project.resolve("settings.gradle.kts"))
                .replace("FAIL_ON_PROJECT_REPOS", "PREFER_SETTINGS"));
        String build = """
                repositories {
                    mavenCentral()
                    mavenLocal()
                    maven("https://user:topsecret@repo.example.com/private") { name = "private" }
                    maven("https://repo.example.com/protected") {
                        name = "protected"
                        credentials { username = "user"; password = "topsecret" }
                    }
                }
                meshdi { repository("company", "https://company.example.com/releases") }
                """;

        write("welcome/build.gradle.kts", welcomeBuild("isolatedLibrary(\"com.example:json:1.5.0\")") + build);
        gradle(":welcome:jar").build();

        Properties descriptor = descriptor("welcome", "1.0.0");
        assertThat(descriptor)
                .containsEntry("repositories.0.id", "MavenRepo")
                .containsEntry("repositories.0.url", "https://repo.maven.apache.org/maven2/")
                .containsEntry("repositories.1.id", "company")
                .containsEntry("repositories.1.url", "https://company.example.com/releases")
                .containsEntry("repositories.2.url", "https://repo.example.com/private")
                .containsEntry("repositories.3.url", "https://repo.example.com/protected")
                .doesNotContainKey("repositories.4.id");
        assertThat(descriptor.toString()).doesNotContain("topsecret");
        assertThat(project.resolve("welcome/build/meshdi/module-build.properties")).content().doesNotContain("topsecret");

        write("welcome/build.gradle.kts", welcomeBuild("sharedLibrary(\"com.example:json:1.5.0\")") + build);
        gradle(":welcome:jar").build();

        assertThat(descriptor("welcome", "1.0.0")).doesNotContainKey("repositories.0.id");
    }

    @Test
    @DisplayName("dependencies that the application cannot load the same way fail the build")
    void invalidLibraries() throws IOException {
        writeStandaloneWelcome();
        write("welcome/build.gradle.kts", welcomeBuild(
                "sharedLibrary(\"com.example:json:1.5.0\") { exclude(group = \"com.example\") }"));
        assertThat(gradle(":welcome:jar").buildAndFail().getOutput()).contains("Library com.example:json uses exclude");

        write("welcome/build.gradle.kts", welcomeBuild("sharedLibrary(files(\"some.jar\"))"));
        assertThat(gradle(":welcome:jar").buildAndFail().getOutput())
                .contains("Dependency on files of sharedLibrary cannot be a library");

        write("welcome/build.gradle.kts", welcomeBuild("") + """
                meshdi { repository("company", "https://user:topsecret@repo.example.com") }
                """);
        assertThat(gradle(":welcome:jar").buildAndFail().getOutput())
                .contains("Repository \"company\" of the meshdi block must have an https address without a user");

        write("welcome/build.gradle.kts", welcomeBuild("""
                sharedLibrary("com.example:json:1.5.0")
                    isolatedLibrary("com.example:json:1.5.0")
                """));
        assertThat(gradle(":welcome:jar").buildAndFail().getOutput())
                .contains("Library com.example:json is both shared and isolated");

        write("welcome/build.gradle.kts", welcomeBuild("sharedLibrary(project(\":greeter\"))"));
        assertThat(gradle(":welcome:jar").buildAndFail().getOutput())
                .contains("Dependency greeter of sharedLibrary cannot be a library");
    }

    @Test
    @DisplayName("a project without a version fails to compile with a clear message")
    void noVersion() throws IOException {
        write("greeter/build.gradle.kts", PLUGIN);

        assertThat(gradle(":greeter:jar").buildAndFail().getOutput()).contains("Module \"greeter\" has no version");
    }

    @Test
    @DisplayName("the Java version and the MeshDI version of the user win over the defaults")
    void userSettingsWin() throws IOException {
        String printSettings = """

                tasks.register("settings") {
                    val javaVersion = java.toolchain.languageVersion.map { it.asInt() }
                    val libraries = configurations.compileOnly.get().allDependencies.map { "${it.name}:${it.version}" }
                    doLast { println("java=${javaVersion.get()} libraries=$libraries") }
                }
                """;
        write("greeter/build.gradle.kts", PLUGIN + printSettings);
        write("welcome/build.gradle.kts", PLUGIN + """
                java { toolchain.languageVersion = JavaLanguageVersion.of(26) }
                meshdi { version = "9.9.9" }
                """ + printSettings);

        String output = gradle("settings").build().getOutput();

        assertThat(output.lines().filter(line -> line.startsWith("java=")))
                .anySatisfy(line -> assertThat(line).startsWith("java=25").contains("meshdi-moduleit-api:" + VERSION))
                .anySatisfy(line -> assertThat(line).startsWith("java=26").contains("meshdi-moduleit-api:9.9.9"));
    }

}
