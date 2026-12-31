package me.bottdev.meshdi.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/// Writes the values that the build knows about a module into a file for the annotation processor.
///
/// The id and the version of every module dependency are read from the descriptor in its jar. The other module is
/// accepted in every version that is compatible with the one the project was compiled against.
@CacheableTask
public abstract class ModuleBuildInfoTask extends DefaultTask {

    private static final String DESCRIPTOR_FILE = "META-INF/meshdi-module";

    /// Layout of the descriptor that this version of the plugin can read.
    private static final String DESCRIPTOR_FORMAT = "1";

    private record ModuleDependency(String version, String source) {}

    /// Returns the version of the project. Not set if the project has none.
    ///
    /// @return the version of the project
    @Input
    @Optional
    public abstract Property<String> getModuleVersion();

    /// Returns the jars of the modules that the project depends on.
    ///
    /// @return the jars of other modules
    @InputFiles
    @PathSensitive(PathSensitivity.NONE)
    public abstract ConfigurableFileCollection getModuleJars();

    /// Returns the names of the dependencies by the path of their jar. Used only for error messages.
    ///
    /// @return the names of the dependencies
    @Internal
    public abstract MapProperty<String, String> getDependencyNames();

    /// Returns the libraries that all modules share, as `group:name` or `group:name:classifier`.
    ///
    /// @return the shared libraries
    @Input
    public abstract ListProperty<String> getSharedLibraries();

    /// Returns the libraries that only this module uses, as `group:name` or `group:name:classifier`.
    ///
    /// @return the isolated libraries
    @Input
    public abstract ListProperty<String> getIsolatedLibraries();

    /// Returns the coordinates with a version, such as `group:name:version`, by the `group:name` of a library.
    ///
    /// @return the libraries that Gradle has found
    @Input
    public abstract MapProperty<String, String> getResolvedLibraries();

    /// Returns the urls of the repositories by their id. They must not contain credentials.
    ///
    /// @return the repositories for isolated libraries
    @Input
    public abstract MapProperty<String, String> getRepositories();

    /// Returns the file for the annotation processor.
    ///
    /// @return the properties file
    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    /// Reads the descriptors of the dependencies and writes the file.
    ///
    /// @throws IOException if a jar cannot be read or the file cannot be written
    @TaskAction
    public void write() throws IOException {
        Map<String, ModuleDependency> dependencies = new TreeMap<>();
        for (File jar : getModuleJars()) {
            String source = getDependencyNames().get().getOrDefault(jar.getPath(), jar.getName());
            Properties descriptor = readDescriptor(jar, source);
            String id = required(descriptor, "id", source);
            ModuleDependency previous = dependencies.put(
                    id, new ModuleDependency(required(descriptor, "version", source), source));
            if (previous != null) throw new GradleException("Module dependencies " + previous.source() + " and "
                    + source + " have the same module id \"" + id + "\".");
        }

        Map<String, String> values = new TreeMap<>();
        if (getModuleVersion().isPresent()) values.put("version", getModuleVersion().get());
        int index = 0;
        for (Map.Entry<String, ModuleDependency> dependency : dependencies.entrySet()) {
            String prefix = "dependencies." + index++ + ".";
            values.put(prefix + "id", dependency.getKey());
            values.put(prefix + "version", "^" + dependency.getValue().version());
        }
        index = 0;
        for (Map.Entry<String, LibraryScope> library : libraries().entrySet()) {
            String prefix = "libraries." + index++ + ".";
            values.put(prefix + "coordinate", library.getKey());
            values.put(prefix + "scope", library.getValue().name());
        }
        index = 0;
        for (Map.Entry<String, String> repository : new TreeMap<>(getRepositories().get()).entrySet()) {
            String prefix = "repositories." + index++ + ".";
            values.put(prefix + "id", repository.getKey());
            values.put(prefix + "url", repository.getValue());
        }
        Files.writeString(getOutputFile().get().getAsFile().toPath(), encode(values), StandardCharsets.UTF_8);
    }

    /// @return the scopes of the libraries by their full coordinate.
    private Map<String, LibraryScope> libraries() {
        Map<String, LibraryScope> libraries = new TreeMap<>();
        for (String library : getSharedLibraries().get()) libraries.put(coordinate(library), LibraryScope.SHARED);
        for (String library : getIsolatedLibraries().get()) {
            if (libraries.put(coordinate(library), LibraryScope.ISOLATED) == LibraryScope.SHARED) {
                throw new GradleException("Library " + library + " is both shared and isolated. Choose one of them.");
            }
        }
        return libraries;
    }

    private String coordinate(String library) {
        String[] parts = library.split(":");
        String resolved = getResolvedLibraries().get().get(parts[0] + ":" + parts[1]);
        if (resolved == null) throw new GradleException("Gradle did not find the version of library " + library + ".");
        return parts.length == 2 ? resolved : resolved + ":" + parts[2];
    }

    private static Properties readDescriptor(File jar, String source) throws IOException {
        Properties descriptor = new Properties();
        try (ZipFile zip = new ZipFile(jar)) {
            ZipEntry entry = zip.getEntry(DESCRIPTOR_FILE);
            if (entry == null) throw new GradleException("Module dependency " + source
                    + " is not a MeshDI module: " + jar.getName() + " has no " + DESCRIPTOR_FILE
                    + ". Use compileOnly for a dependency that is not a module.");
            try (InputStream in = zip.getInputStream(entry)) {
                descriptor.load(in);
            }
        }
        String format = descriptor.getProperty("format");
        if (!DESCRIPTOR_FORMAT.equals(format)) throw new GradleException("Module dependency " + source
                + " has a descriptor in the unsupported format " + format
                + ". Build it with the same version of MeshDI.");
        return descriptor;
    }

    private static String required(Properties descriptor, String key, String source) {
        String value = descriptor.getProperty(key);
        if (value == null || value.isBlank()) throw new GradleException(
                "The descriptor of module dependency " + source + " has no " + key + ".");
        return value.trim();
    }

    /// Escapes the values like [Properties#store], but without the comment with the current time.
    private static String encode(Map<String, String> values) throws IOException {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String> value : values.entrySet()) {
            Properties single = new Properties();
            single.setProperty(value.getKey(), value.getValue());
            StringWriter writer = new StringWriter();
            single.store(writer, null);
            writer.toString().lines()
                    .filter(line -> !line.startsWith("#"))
                    .forEach(line -> out.append(line).append('\n'));
        }
        return out.toString();
    }

}
