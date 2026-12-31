package me.bottdev.meshdi.moduleit.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.Compiler;
import com.google.testing.compile.JavaFileObjects;
import me.bottdev.kern.dependency.DependOrder;
import me.bottdev.kern.dependency.DependencyLink;
import me.bottdev.kern.dependency.versioned.VersionedDependencyRequest;
import me.bottdev.meshdi.moduleit.api.ModuleDescriptor;
import me.bottdev.meshdi.moduleit.api.ModuleDescriptorCodec;
import me.bottdev.meshdi.moduleit.api.library.LibraryRequirement;
import me.bottdev.meshdi.moduleit.api.library.LibraryScope;
import me.bottdev.meshdi.moduleit.api.library.RepositoryDeclaration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.tools.StandardLocation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/// What the processor writes into the descriptor, with and without values of the build.
class ModuleMetaProcessorTest {

    @TempDir
    Path directory;

    /// @param options the options of `@Module`
    /// @param buildInfo the content of the file that the build passes, or `null` for a build that passes nothing
    private Compilation compile(String options, String buildInfo) throws IOException {
        Compiler compiler = Compiler.javac().withProcessors(new ModuleMetaProcessor());
        if (buildInfo != null) {
            Path file = Files.writeString(directory.resolve("build.properties"), buildInfo);
            compiler = compiler.withOptions("-A" + ModuleBuildInfo.OPTION + "=" + file);
        }
        return compiler.compile(JavaFileObjects.forSourceString("test.Main", """
                package test;

                import me.bottdev.kern.dependency.DependencyLink;
                import me.bottdev.meshdi.moduleit.api.annotations.DependsOn;
                import me.bottdev.meshdi.moduleit.api.annotations.Library;
                import me.bottdev.meshdi.moduleit.api.annotations.Module;
                import me.bottdev.meshdi.moduleit.api.annotations.Repository;
                import me.bottdev.meshdi.moduleit.api.library.LibraryScope;

                @Module(%s)
                public class Main {}
                """.formatted(options)));
    }

    private static ModuleDescriptor descriptor(Compilation compilation) throws IOException {
        assertThat(compilation).succeeded();
        String file = ModuleDescriptor.DESCRIPTOR_FILE;
        return ModuleDescriptorCodec.decode(compilation.generatedFile(StandardLocation.CLASS_OUTPUT, file)
                .orElseThrow()
                .getCharContent(true)
                .toString());
    }

    private static VersionedDependencyRequest<String> required(String id, String range) {
        return new VersionedDependencyRequest<>(id, DependencyLink.REQUIRED, DependOrder.AFTER, range);
    }

    @Test
    @DisplayName("without values of the build only the annotation is used")
    void withoutBuild() throws IOException {
        ModuleDescriptor descriptor = descriptor(compile(
                "id = \"main\", version = \"1.2.0\", dependencies = @DependsOn(id = \"greeter\")", null));

        assertThat(descriptor.version()).isEqualTo("1.2.0");
        assertThat(descriptor.getVersionedDependencies()).containsExactly(required("greeter", "*"));
    }

    @Test
    @DisplayName("the version of the build is used when the annotation has none")
    void versionOfTheBuild() throws IOException {
        assertThat(descriptor(compile("id = \"main\"", "version=2.0.0")).version()).isEqualTo("2.0.0");
    }

    @Test
    @DisplayName("the version of the annotation wins")
    void versionOfTheAnnotationWins() throws IOException {
        ModuleDescriptor descriptor = descriptor(compile("id = \"main\", version = \"1.2.0\"", "version=2.0.0"));

        assertThat(descriptor.version()).isEqualTo("1.2.0");
    }

    @Test
    @DisplayName("a module without any version is an error")
    void missingVersion() throws IOException {
        assertThat(compile("id = \"main\"", null)).hadErrorContaining("Module \"main\" has no version");
        assertThat(compile("id = \"main\"", "")).hadErrorContaining("Module \"main\" has no version");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.x", "1.0", "latest"})
    @DisplayName("an invalid version is an error, wherever it comes from")
    void invalidVersion(String version) throws IOException {
        assertThat(compile("id = \"main\", version = \"" + version + "\"", null))
                .hadErrorContaining("Module version has incorrect format: " + version);
        assertThat(compile("id = \"main\"", "version=" + version))
                .hadErrorContaining("Module version has incorrect format: " + version);
    }

    @Test
    @DisplayName("dependencies of the build are added, and @DependsOn with the same id replaces them")
    void mergesDependencies() throws IOException {
        ModuleDescriptor descriptor = descriptor(compile("""
                id = "main",
                dependencies = @DependsOn(id = "greeter", version = ">=1.0.0", link = DependencyLink.OPTIONAL)
                """, """
                version=1.0.0
                dependencies.0.id=clock
                dependencies.0.version=^0.3.0
                dependencies.1.id=greeter
                dependencies.1.version=^1.2.0
                """));

        assertThat(descriptor.getVersionedDependencies()).containsExactlyInAnyOrder(
                new VersionedDependencyRequest<>("greeter", DependencyLink.OPTIONAL, DependOrder.AFTER, ">=1.0.0"),
                required("clock", "^0.3.0")
        );
    }

    @Test
    @DisplayName("an annotation without values takes everything from the build")
    void everythingFromTheBuild() throws IOException {
        ModuleDescriptor descriptor = descriptor(compile("", """
                id=main
                version=1.0.0
                exports.0=test
                exports.1=test.api
                """));

        assertThat(descriptor.id()).isEqualTo("main");
        assertThat(descriptor.version()).isEqualTo("1.0.0");
        assertThat(descriptor.exports()).containsExactlyInAnyOrder("test", "test.api");
    }

    @Test
    @DisplayName("the same id can be in both places, and exports of both are used once")
    void idAndExportsOfBoth() throws IOException {
        ModuleDescriptor descriptor = descriptor(compile(
                "id = \"main\", version = \"1.0.0\", exports = \"test\"", "id=main\nexports.0=test\nexports.1=test.api"));

        assertThat(descriptor.id()).isEqualTo("main");
        assertThat(descriptor.exports()).containsExactlyInAnyOrder("test", "test.api");
    }

    @Test
    @DisplayName("another id in the build is an error")
    void differentIds() throws IOException {
        assertThat(compile("id = \"main\", version = \"1.0.0\"", "id=other")).hadErrorContaining(
                "The module has the id \"main\" in @Module, but \"other\" in the build");
    }

    @Test
    @DisplayName("two modules are an error, also when both take the id of the build")
    void twoModules() throws IOException {
        assertThat(compile(") class Other {} @Module(", "id=main\nversion=1.0.0"))
                .hadErrorContaining("Project can contain only one module");
    }

    @Test
    @DisplayName("a dependency on the id that comes from the build is an error")
    void dependencyOnIdOfTheBuild() throws IOException {
        assertThat(compile("", "id=main\nversion=1.0.0\ndependencies.0.id=main\ndependencies.0.version=*"))
                .hadErrorContaining("Module \"main\" depends on a module with the same id");
    }

    @Test
    @DisplayName("a module without any id is an error")
    void missingId() throws IOException {
        assertThat(compile("version = \"1.0.0\"", null)).hadErrorContaining("The module has no id");
    }

    @Test
    @DisplayName("the api version comes from the annotation, then from the build, and is * without both")
    void apiVersion() throws IOException {
        assertThat(descriptor(compile("id = \"main\", version = \"1.0.0\"", "")).apiVersion()).hasToString(">=0.0.0");
        assertThat(descriptor(compile("id = \"main\", version = \"1.0.0\"", "apiVersion=^2.0.0")).apiVersion())
                .hasToString(">=2.0.0 and <3.0.0");
        assertThat(descriptor(compile("id = \"main\", version = \"1.0.0\", apiVersion = \"*\"", "apiVersion=^2.0.0"))
                .apiVersion()).hasToString(">=0.0.0");
    }

    @Test
    @DisplayName("a dependency of the build can have a link and an order")
    void linkAndOrderOfTheBuild() throws IOException {
        ModuleDescriptor descriptor = descriptor(compile("id = \"main\", version = \"1.0.0\"", """
                dependencies.0.id=internal
                dependencies.0.version=1.0.0
                dependencies.0.link=OPTIONAL
                dependencies.0.order=BEFORE
                """));

        assertThat(descriptor.getVersionedDependencies()).containsExactly(
                new VersionedDependencyRequest<>("internal", DependencyLink.OPTIONAL, DependOrder.BEFORE, "1.0.0"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"=unspecified", "property 'version'"})
    @DisplayName("a text that is not a range is an error")
    void invalidRange(String range) throws IOException {
        assertThat(compile("id = \"main\", version = \"1.0.0\"", "apiVersion=" + range))
                .hadErrorContaining("Module api version range has incorrect format: " + range);
        assertThat(compile("id = \"main\", version = \"1.0.0\", dependencies = @DependsOn(id = \"a\", version = \""
                + range + "\")", null)).hadErrorContaining("Version range of module's dependency \"a\"");
    }

    @Test
    @DisplayName("libraries of the build are added, and one that is in both places is added once")
    void mergesLibraries() throws IOException {
        ModuleDescriptor descriptor = descriptor(compile("""
                id = "main",
                version = "1.0.0",
                libraries = @Library(value = "com.example:json:2.0.0")
                """, """
                libraries.0.coordinate=com.example:json:2.0.0
                libraries.0.scope=SHARED
                libraries.1.coordinate=com.example:json:2.0.0:extra
                libraries.1.scope=SHARED
                libraries.2.coordinate=com.example:text:3.0.0
                libraries.2.scope=ISOLATED
                """));

        assertThat(descriptor.libraries()).containsExactlyInAnyOrder(
                new LibraryRequirement("com.example:json:2.0.0", LibraryScope.SHARED),
                new LibraryRequirement("com.example:json:2.0.0:extra", LibraryScope.SHARED),
                new LibraryRequirement("com.example:text:3.0.0", LibraryScope.ISOLATED)
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {"com.example:json:1.0.0,SHARED", "com.example:json:2.0.0,ISOLATED"})
    @DisplayName("a library with another version or scope in the build is an error")
    void conflictingLibrary(String fromBuild) throws IOException {
        String[] library = fromBuild.split(",");

        assertThat(compile(
                "id = \"main\", version = \"1.0.0\", libraries = @Library(\"com.example:json:2.0.0\")",
                "libraries.0.coordinate=" + library[0] + "\nlibraries.0.scope=" + library[1]
        )).hadErrorContaining("Library com.example:json:2.0.0 (SHARED) of @Module is different in the build: "
                + library[0] + " (" + library[1] + ")");
    }

    private static final String TWO_REPOSITORIES = """
            repositories.0.id=company
            repositories.0.url=https://repo.example.com/releases/
            repositories.1.id=other
            repositories.1.url=https://other.example.com
            """;

    @Test
    @DisplayName("repositories of the build are added only for isolated libraries")
    void mergesRepositories() throws IOException {
        String module = """
                id = "main", version = "1.0.0",
                repositories = @Repository(id = "company", url = "https://repo.example.com/releases"),
                libraries = @Library(value = "com.example:json:1.0.0", scope = LibraryScope.%s)
                """;
        RepositoryDeclaration company = new RepositoryDeclaration("company", "https://repo.example.com/releases");
        RepositoryDeclaration other = new RepositoryDeclaration("other", "https://other.example.com");

        assertThat(descriptor(compile(module.formatted("ISOLATED"), TWO_REPOSITORIES)).repositories())
                .containsExactlyInAnyOrder(company, other);
        assertThat(descriptor(compile(module.formatted("SHARED"), TWO_REPOSITORIES)).repositories())
                .containsExactly(company);
    }

    @Test
    @DisplayName("a repository with the same id and another address in the build is an error")
    void conflictingRepository() throws IOException {
        assertThat(compile("""
                id = "main", version = "1.0.0",
                repositories = @Repository(id = "company", url = "https://old.example.com"),
                libraries = @Library(value = "com.example:json:1.0.0", scope = LibraryScope.ISOLATED)
                """, TWO_REPOSITORIES)).hadErrorContaining("Repository \"company\" of @Module has the address");
    }

    @Test
    @DisplayName("a dependency of the build with the id of the module itself is an error")
    void dependsOnItself() throws IOException {
        assertThat(compile("id = \"main\"", "version=1.0.0\ndependencies.0.id=main\ndependencies.0.version=^1.0.0"))
                .hadErrorContaining("Module \"main\" depends on a module with the same id");
    }

}
