package me.bottdev.meshdi.gradle;

import org.gradle.api.NamedDomainObjectProvider;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.ArtifactCollection;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ConfigurationContainer;
import org.gradle.api.artifacts.DependencyScopeConfiguration;
import org.gradle.api.artifacts.ResolvableConfiguration;
import org.gradle.api.artifacts.dsl.DependencyHandler;
import org.gradle.api.artifacts.result.ResolvedArtifactResult;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.LibraryElements;
import org.gradle.api.attributes.Usage;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.plugins.JavaLibraryPlugin;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.jvm.toolchain.JavaLanguageVersion;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

/// Sets up a project that builds a MeshDI module.
///
/// - Adds the API and the annotation processors of MeshDI.
/// - Gives the version of the project and the values of [MeshdiExtension] to the module.
/// - Turns every dependency of the configuration [#MODULE_DEPENDENCY] into a dependency between modules.
/// - Declares the dependencies of the configurations in [LibraryScope] as libraries of the module,
///   and the repositories that they come from.
///
/// The values are written to a file that the annotation processor reads. The processor merges them with
/// `@Module` and writes the descriptor of the module.
public class MeshdiModulePlugin implements Plugin<Project> {

    /// Name of the configuration for other modules that the project uses.
    public static final String MODULE_DEPENDENCY = "moduleDependency";

    /// Name of the task that writes the values for the annotation processor.
    public static final String BUILD_INFO_TASK = "moduleBuildInfo";

    private static final int JAVA_VERSION = 25;

    @Override
    public void apply(Project project) {
        project.getPluginManager().apply(JavaLibraryPlugin.class);

        MeshdiExtension extension = project.getExtensions().create("meshdi", MeshdiExtension.class);
        extension.getVersion().convention(pluginVersion());
        // The version can be set after the plugin is applied, so it is read later.
        extension.getModuleVersion().convention(project.provider(() -> {
            String version = project.getVersion().toString();
            return version.equals(Project.DEFAULT_VERSION) ? null : version;
        }));

        project.getExtensions().getByType(JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().convention(JavaLanguageVersion.of(JAVA_VERSION));

        addArtifacts(project.getDependencies(), extension.getVersion());

        NamedDomainObjectProvider<ResolvableConfiguration> moduleJars = createConfigurations(project);
        TaskProvider<ModuleBuildInfoTask> buildInfo = registerBuildInfoTask(project, moduleJars);
        addLibraries(project, buildInfo);
        addRepositories(project, extension, buildInfo);
        buildInfo.configure(task -> {
            task.getMeshdiVersion().set(extension.getVersion());
            task.getModuleId().set(extension.getId());
            task.getModuleVersion().set(extension.getModuleVersion());
            task.getApiVersion().set(extension.getApiVersion());
            task.getExportedPackages().set(extension.getExportedPackages());
            task.getRequiredModules().set(extension.getModules());
        });

        ModuleBuildInfoArgument argument = project.getObjects().newInstance(ModuleBuildInfoArgument.class);
        argument.getBuildInfo().set(buildInfo.flatMap(ModuleBuildInfoTask::getOutputFile));
        project.getTasks().named(JavaPlugin.COMPILE_JAVA_TASK_NAME, JavaCompile.class, task ->
                task.getOptions().getCompilerArgumentProviders().add(argument));
    }

    private static void addArtifacts(DependencyHandler dependencies, Provider<String> version) {
        Provider<String> api = version.map(value -> "me.bottdev:meshdi-moduleit-api:" + value);
        dependencies.addProvider(JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME, api);
        dependencies.addProvider(JavaPlugin.TEST_IMPLEMENTATION_CONFIGURATION_NAME, api);
        dependencies.addProvider(JavaPlugin.ANNOTATION_PROCESSOR_CONFIGURATION_NAME,
                version.map(value -> "me.bottdev:meshdi-processor:" + value));
        dependencies.addProvider(JavaPlugin.ANNOTATION_PROCESSOR_CONFIGURATION_NAME,
                version.map(value -> "me.bottdev:meshdi-moduleit-processor:" + value));
    }

    /// @return the configuration with the jars of the modules that the project depends on directly.
    private static NamedDomainObjectProvider<ResolvableConfiguration> createConfigurations(Project project) {
        ConfigurationContainer configurations = project.getConfigurations();
        ObjectFactory objects = project.getObjects();

        Configuration modules = createProvidedConfiguration(
                configurations, MODULE_DEPENDENCY, "Other MeshDI modules that this module uses.");

        return configurations.resolvable(MODULE_DEPENDENCY + "Jars", it -> {
            it.setDescription("Jars of the MeshDI modules that this module uses directly.");
            it.extendsFrom(modules);
            it.setTransitive(false);
            requestJars(it, objects);
        });
    }

    /// Creates a configuration for something that the application provides at run time.
    /// The code and the tests of the module can use it, but it does not become a part of the module.
    private static Configuration createProvidedConfiguration(
            ConfigurationContainer configurations,
            String name,
            String description
    ) {
        Configuration created = configurations.dependencyScope(name, (DependencyScopeConfiguration it) ->
                it.setDescription(description)).get();
        configurations.named(JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME, it -> it.extendsFrom(created));
        configurations.named(JavaPlugin.TEST_IMPLEMENTATION_CONFIGURATION_NAME, it -> it.extendsFrom(created));
        return created;
    }

    private static void requestJars(Configuration configuration, ObjectFactory objects) {
        configuration.attributes(attributes -> {
            attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_API));
            attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
            // Without it Gradle can give the class directory of a project, which has no descriptor.
            attributes.attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE,
                    objects.named(LibraryElements.class, LibraryElements.JAR));
        });
    }

    private static void addLibraries(Project project, TaskProvider<ModuleBuildInfoTask> buildInfo) {
        ConfigurationContainer configurations = project.getConfigurations();

        Configuration shared = createProvidedConfiguration(configurations, LibraryScope.SHARED.configuration(),
                "Libraries that this module shares with all other modules.");
        Configuration isolated = createProvidedConfiguration(configurations, LibraryScope.ISOLATED.configuration(),
                "Libraries that only this module uses.");

        NamedDomainObjectProvider<ResolvableConfiguration> versions = configurations.resolvable("libraryVersions", it -> {
            it.setDescription("Finds the versions of the libraries of this module.");
            it.extendsFrom(shared, isolated);
            requestJars(it, project.getObjects());
            // The module must get the versions that it is compiled with.
            it.shouldResolveConsistentlyWith(
                    configurations.getByName(JavaPlugin.COMPILE_CLASSPATH_CONFIGURATION_NAME));
        });
        Provider<Map<String, String>> resolved = versions.get().getIncoming().getResolutionResult().getRootComponent()
                .map(ModuleLibraries::resolvedCoordinates);

        buildInfo.configure(task -> {
            task.getSharedLibraries().set(project.provider(() -> ModuleLibraries.declaredIn(shared)));
            task.getIsolatedLibraries().set(project.provider(() -> ModuleLibraries.declaredIn(isolated)));
            task.getResolvedLibraries().set(resolved);
        });

        DependencyHandler dependencies = project.getDependencies();
        dependencies.getExtensions().add(LibraryDependencies.class, "library", new LibraryDependencies(dependencies));
    }

    private static void addRepositories(
            Project project,
            MeshdiExtension extension,
            TaskProvider<ModuleBuildInfoTask> buildInfo
    ) {
        buildInfo.configure(task -> {
            task.getRepositories().putAll(project.provider(() -> ModuleRepositories.of(project.getRepositories())));
            // Added last, so it wins over a repository of the project with the same name.
            task.getRepositories().putAll(extension.getRepositories());
        });
    }

    private static TaskProvider<ModuleBuildInfoTask> registerBuildInfoTask(
            Project project,
            NamedDomainObjectProvider<ResolvableConfiguration> moduleJars
    ) {
        ArtifactCollection artifacts = moduleJars.get().getIncoming().getArtifacts();
        Provider<Map<String, String>> names = artifacts.getResolvedArtifacts().map(results -> results.stream()
                .collect(Collectors.toMap(
                        result -> result.getFile().getPath(),
                        MeshdiModulePlugin::displayName,
                        (first, second) -> first
                )));

        return project.getTasks().register(BUILD_INFO_TASK, ModuleBuildInfoTask.class, task -> {
            task.setDescription("Writes what the build knows about the module for the MeshDI annotation processor.");
            task.getModuleJars().from(artifacts.getArtifactFiles());
            task.getDependencyNames().set(names);
            task.getOutputFile().set(project.getLayout().getBuildDirectory().file("meshdi/module-build.properties"));
        });
    }

    private static String displayName(ResolvedArtifactResult artifact) {
        return artifact.getId().getComponentIdentifier().getDisplayName();
    }

    private static String pluginVersion() {
        Properties properties = new Properties();
        try (InputStream in = MeshdiModulePlugin.class.getResourceAsStream("plugin.properties")) {
            properties.load(in);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return properties.getProperty("version");
    }

}
