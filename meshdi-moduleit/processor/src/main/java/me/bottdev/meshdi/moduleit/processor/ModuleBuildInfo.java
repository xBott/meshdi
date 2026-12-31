package me.bottdev.meshdi.moduleit.processor;

import me.bottdev.kern.dependency.DependOrder;
import me.bottdev.kern.dependency.DependencyLink;
import me.bottdev.meshdi.moduleit.api.library.LibraryScope;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/// Values of a module that the build tool knows, such as the version of the Gradle project.
///
/// They are read from a properties file whose path is the processor option [#OPTION]:
///
/// ```properties
/// id=welcome
/// version=1.0.0
/// apiVersion=^2.0.0
/// exports.0=com.example.welcome
/// dependencies.0.id=greeter
/// dependencies.0.version=^1.2.0
/// dependencies.0.link=REQUIRED
/// dependencies.0.order=AFTER
/// libraries.0.coordinate=com.google.code.gson:gson:2.11.0
/// libraries.0.scope=SHARED
/// repositories.0.id=company
/// repositories.0.url=https://repo.example.com/releases
/// ```
///
/// @param id the id of the module, or an empty string if the build has none
/// @param version the version of the project, or an empty string if it has none
/// @param apiVersion the range of application versions, or an empty string if the build has none
/// @param exports the packages that other modules can use
/// @param dependencies the modules that the project depends on
/// @param libraries the libraries that the application downloads for the module
/// @param repositories the repositories that the project uses
record ModuleBuildInfo(
        String id,
        String version,
        String apiVersion,
        List<String> exports,
        List<ModuleMetaProcessor.DependencyRepresentation> dependencies,
        List<ModuleMetaProcessor.LibraryRepresentation> libraries,
        List<ModuleMetaProcessor.RepositoryRepresentation> repositories
) {

    /// Name of the option. The Gradle plugin of MeshDI passes it, so both must use the same name.
    static final String OPTION = "meshdi.module.build";

    static final ModuleBuildInfo EMPTY = new ModuleBuildInfo("", "", "", List.of(), List.of(), List.of(), List.of());

    /// Reads the file that the option points to.
    ///
    /// @param path the value of the option, or `null` if the build does not set it
    /// @return the values of the build, or [#EMPTY] without the option
    static ModuleBuildInfo read(String path) {
        if (path == null) return EMPTY;

        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of(path))) {
            properties.load(reader);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read the file of the option " + OPTION + ": " + path, ex);
        }

        List<String> exports = new ArrayList<>();
        for (int i = 0; properties.containsKey("exports." + i); i++) exports.add(properties.getProperty("exports." + i));

        List<ModuleMetaProcessor.DependencyRepresentation> dependencies = new ArrayList<>();
        for (int i = 0; properties.containsKey("dependencies." + i + ".id"); i++) {
            dependencies.add(new ModuleMetaProcessor.DependencyRepresentation(
                    properties.getProperty("dependencies." + i + ".id"),
                    DependencyLink.valueOf(properties.getProperty("dependencies." + i + ".link", "REQUIRED")),
                    DependOrder.valueOf(properties.getProperty("dependencies." + i + ".order", "AFTER")),
                    properties.getProperty("dependencies." + i + ".version", "*")
            ));
        }
        List<ModuleMetaProcessor.LibraryRepresentation> libraries = new ArrayList<>();
        for (int i = 0; properties.containsKey("libraries." + i + ".coordinate"); i++) {
            libraries.add(new ModuleMetaProcessor.LibraryRepresentation(
                    properties.getProperty("libraries." + i + ".coordinate"),
                    LibraryScope.valueOf(properties.getProperty("libraries." + i + ".scope"))
            ));
        }
        List<ModuleMetaProcessor.RepositoryRepresentation> repositories = new ArrayList<>();
        for (int i = 0; properties.containsKey("repositories." + i + ".id"); i++) {
            repositories.add(new ModuleMetaProcessor.RepositoryRepresentation(
                    properties.getProperty("repositories." + i + ".id"),
                    properties.getProperty("repositories." + i + ".url")
            ));
        }
        return new ModuleBuildInfo(
                properties.getProperty("id", ""),
                properties.getProperty("version", ""),
                properties.getProperty("apiVersion", ""),
                List.copyOf(exports),
                List.copyOf(dependencies),
                List.copyOf(libraries),
                List.copyOf(repositories)
        );
    }

}
