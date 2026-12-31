package me.bottdev.meshdi.moduleit.processor;

import com.google.auto.service.AutoService;
import lombok.Builder;
import lombok.NonNull;
import me.bottdev.kern.dependency.DependOrder;
import me.bottdev.kern.dependency.DependencyLink;
import me.bottdev.kern.dependency.versioned.VersionedDependencyRequest;
import me.bottdev.meshdi.moduleit.api.ModuleDescriptor;
import me.bottdev.meshdi.moduleit.api.ModuleDescriptorCodec;
import me.bottdev.meshdi.moduleit.api.annotations.Module;
import me.bottdev.kern.meta.apt.AbstractMetaProcessor;
import me.bottdev.kern.meta.core.FileWriter;
import me.bottdev.kern.meta.core.configuration.ProcessorConfigurationBuilder;
import me.bottdev.kern.meta.core.models.ModelKind;
import me.bottdev.kern.meta.core.models.type.ClassModel;
import me.bottdev.meshdi.moduleit.api.library.LibraryRequirement;
import me.bottdev.meshdi.moduleit.api.library.LibraryScope;
import me.bottdev.meshdi.moduleit.api.library.RepositoryDeclaration;
import org.semver4j.Semver;
import org.semver4j.range.RangeListFactory;

import javax.annotation.processing.Processor;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static me.bottdev.kern.meta.core.diagnostic.DiagnosticRuleResult.error;
import static me.bottdev.kern.meta.core.diagnostic.DiagnosticRuleResult.ok;

@AutoService(Processor.class)
public class ModuleMetaProcessor extends AbstractMetaProcessor {


    record DependencyRepresentation(
            String id,
            DependencyLink link,
            DependOrder order,
            String version
    ) {}

    record RepositoryRepresentation(
            @NonNull String id,
            @NonNull String url
    ) {

        /// @return `true` if both have the same id and the same url, with or without a slash at the end.
        boolean isSame(RepositoryRepresentation other) {
            return id.equals(other.id) && withoutSlash(url).equals(withoutSlash(other.url));
        }

        private static String withoutSlash(String url) {
            return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        }

    }

    record LibraryRepresentation(
            @NonNull String coordinate,
            @NonNull LibraryScope scope
    ) {

        /// @return the coordinate without its version, which is the third part.
        String withoutVersion() {
            String[] parts = coordinate.split(":");
            return IntStream.range(0, parts.length)
                    .filter(index -> index != 2)
                    .mapToObj(index -> parts[index])
                    .collect(Collectors.joining(":"));
        }

    }

    @Builder
    private record ModuleRepresentation(
            @NonNull ClassModel model,
            @NonNull String id,
            @NonNull String version,
            @NonNull String apiVersion,
            @NonNull List<DependencyRepresentation> dependencies,
            @NonNull String[] exports,
            @NonNull List<RepositoryRepresentation> repositories,
            @NonNull List<LibraryRepresentation> libraries
    ) {}

    private ModuleRepresentation discovered = null;

    @Override
    public Set<String> getSupportedOptions() {
        Set<String> options = new HashSet<>(super.getSupportedOptions());
        options.add(ModuleBuildInfo.OPTION);
        return options;
    }

    private ModuleBuildInfo buildInfo() {
        return ModuleBuildInfo.read(processingEnv.getOptions().get(ModuleBuildInfo.OPTION));
    }

    /// Adds the dependencies known to the build. A `@DependsOn` with the same id replaces the one of the build.
    private static List<DependencyRepresentation> mergeDependencies(
            List<DependencyRepresentation> declared,
            List<DependencyRepresentation> fromBuild
    ) {
        Set<String> declaredIds = declared.stream().map(DependencyRepresentation::id).collect(Collectors.toSet());
        return Stream.concat(
                declared.stream(),
                fromBuild.stream().filter(dependency -> !declaredIds.contains(dependency.id()))
        ).toList();
    }

    /// Adds the libraries known to the build. A library that is in both places is added once.
    private static List<LibraryRepresentation> mergeLibraries(
            List<LibraryRepresentation> declared,
            List<LibraryRepresentation> fromBuild
    ) {
        return Stream.concat(declared.stream(), fromBuild.stream()).distinct().toList();
    }

    /// Adds the repositories known to the build. Only isolated libraries use repositories of a module,
    /// so without such a library they are left out.
    private static List<RepositoryRepresentation> mergeRepositories(
            List<RepositoryRepresentation> declared,
            List<RepositoryRepresentation> fromBuild,
            List<LibraryRepresentation> libraries
    ) {
        if (libraries.stream().noneMatch(library -> library.scope() == LibraryScope.ISOLATED)) return declared;
        return Stream.concat(
                declared.stream(),
                fromBuild.stream().filter(repository -> declared.stream().noneMatch(repository::isSame))
        ).toList();
    }

    /// Module repositories must be `https`: over plain `http` an artifact and its checksum
    /// can both be replaced in transit.
    private boolean isValidUrl(String urlString) {
        return RepositoryDeclaration.isSecureUrl(urlString);
    }

    /// The parser does not throw for a text that is not a range. It returns a range without any version.
    private static boolean isValidRange(String range) {
        try {
            return !RangeListFactory.create(range).get().isEmpty();
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean isValidMavenCoordinate(String coordinate) {
        if (coordinate == null || coordinate.trim().isEmpty()) {
            return false;
        }

        String[] parts = coordinate.split(":");

        if (parts.length < 3 || parts.length > 5) {
            return false;
        }

        String partRegex = "^[A-Za-z0-9_\\-.]+$";

        for (String part : parts) {
            if (part == null || part.trim().isEmpty() || !part.matches(partRegex)) {
                return false;
            }
        }

        return true;
    }

    @Override
    protected void configure(ProcessorConfigurationBuilder builder) {

        builder.select(ModelKind.CLASS, Module.class)
                .map(model -> {
                    Module module = model.annotation(Module.class).orElseThrow();
                    ModuleBuildInfo build = buildInfo();
                    String id = module.id().isBlank() ? build.id() : module.id();
                    String version = module.version().isBlank() ? build.version() : module.version();
                    String apiVersion = Stream.of(module.apiVersion(), build.apiVersion(), "*")
                            .filter(range -> !range.isBlank())
                            .findFirst()
                            .orElseThrow();

                    List<DependencyRepresentation> declared = Arrays.stream(module.dependencies())
                            .map(dependsOn -> new DependencyRepresentation(
                                    dependsOn.id(),
                                    dependsOn.link(),
                                    dependsOn.order(),
                                    dependsOn.version()
                                    )
                            ).toList();
                    List<DependencyRepresentation> dependencies = mergeDependencies(declared, build.dependencies());

                    String[] exports = Stream.concat(Arrays.stream(module.exports()), build.exports().stream())
                            .distinct()
                            .toArray(String[]::new);

                    List<RepositoryRepresentation> declaredRepositories = Arrays.stream(module.repositories())
                            .map(repository -> new RepositoryRepresentation(repository.id(), repository.url()))
                            .toList();

                    List<LibraryRepresentation> declaredLibraries = Arrays.stream(module.libraries())
                            .map(library -> new LibraryRepresentation(library.value(), library.scope()))
                            .toList();
                    List<LibraryRepresentation> libraries = mergeLibraries(declaredLibraries, build.libraries());
                    List<RepositoryRepresentation> repositories =
                            mergeRepositories(declaredRepositories, build.repositories(), libraries);

                    return ModuleRepresentation.builder()
                            .model(model)
                            .id(id)
                            .version(version)
                            .apiVersion(apiVersion)
                            .dependencies(dependencies)
                            .exports(exports)
                            .repositories(repositories)
                            .libraries(libraries)
                            .build();

                })
                .validate(rules -> rules
                        .rule(_ -> discovered == null ? ok() : error("Project can contain only one module."))
                        .rule(representation -> representation.id().isBlank()
                                ? error("The module has no id. Set it in @Module, or in the meshdi block of the build "
                                        + "script if you use the MeshDI plugin.")
                                : ok())
                        .rule(representation -> {
                            String fromBuild = buildInfo().id();
                            return fromBuild.isBlank() || fromBuild.equals(representation.id()) ? ok() : error(
                                    "The module has the id \"" + representation.id() + "\" in @Module, but \""
                                            + fromBuild + "\" in the build. Set it in one place only."
                            );
                        })
                        .rule(representation -> {
                            if (representation.version().isBlank()) return error(
                                    "Module \"" + representation.id() + "\" has no version. " +
                                            "Set it in @Module, or set the version of the Gradle project " +
                                            "if you use the MeshDI plugin."
                            );
                            if (Semver.parse(representation.version()) == null) return error(
                                    "Module version has incorrect format: " +
                                            representation.version() +
                                            ". Use a full SemVer version, such as 1.0.0."
                            );
                            return ok();
                        })
                        .rule(representation -> {
                            boolean dependsOnItself = buildInfo().dependencies().stream()
                                    .anyMatch(dependency -> dependency.id().equals(representation.id()));
                            return dependsOnItself
                                    ? error("Module \"" + representation.id() + "\" depends on a module with the same id.")
                                    : ok();
                        })
                        .rule(representation -> {
                            return isValidRange(representation.apiVersion()) ? ok() : error(
                                    "Module api version range has incorrect format: " +
                                            representation.apiVersion() +
                                            ". Follow SemVer format, such as >=1.0.0 <2.0.0."
                            );
                        })
                        .rule(representation -> {
                            for (DependencyRepresentation dependency : representation.dependencies()) {
                                if (!isValidRange(dependency.version())) return error(
                                        "Version range of module's dependency \"" +
                                                dependency.id() +
                                                "\" has incorrect format: " +
                                                dependency.version() +
                                                ". Follow SemVer format."
                                );
                            }
                            return ok();
                        })
                        .rule(representation -> {
                            for (RepositoryRepresentation repository : representation.repositories()) {
                                if (!isValidUrl(repository.url())) return error(
                                        "Declared repository \"" +
                                                repository.id() +
                                                "\" must have a valid https URL, but got: " +
                                                repository.url()
                                );
                            }
                            return ok();
                        })
                        .rule(representation -> {
                            for (LibraryRepresentation library : representation.libraries) {
                                if (!isValidMavenCoordinate(library.coordinate)) return error(
                                        "Required library has incorrect maven coordinate format: \"" +
                                                library.coordinate()
                                );
                            }
                            return ok();
                        })
                        .rule(representation -> {
                            for (LibraryRepresentation fromBuild : buildInfo().libraries()) {
                                for (LibraryRepresentation library : representation.libraries()) {
                                    if (library.equals(fromBuild)
                                            || !library.withoutVersion().equals(fromBuild.withoutVersion())) continue;
                                    return error("Library " + library.coordinate() + " (" + library.scope()
                                            + ") of @Module is different in the build: " + fromBuild.coordinate()
                                            + " (" + fromBuild.scope() + "). Declare it in one place only.");
                                }
                            }
                            return ok();
                        })
                        .rule(representation -> {
                            for (RepositoryRepresentation fromBuild : buildInfo().repositories()) {
                                // It is missing if the module has no isolated library, and then it is not used.
                                if (representation.repositories().stream().noneMatch(fromBuild::equals)) continue;
                                for (RepositoryRepresentation repository : representation.repositories()) {
                                    if (repository.isSame(fromBuild) || !repository.id().equals(fromBuild.id())) continue;
                                    return error("Repository \"" + repository.id() + "\" of @Module has the address "
                                            + repository.url() + ", but in the build it is " + fromBuild.url()
                                            + ". Use another id.");
                                }
                            }
                            return ok();
                        })
                )
                .run(representation -> discovered = representation);

        builder.afterAll()
                .generate(() -> {
                    // Nothing to describe when the compilation unit has no @Module class.
                    if (discovered == null) return;
                    generateDescriptorFile(discovered);
                });

    }

    /// Writes the descriptor as data. The host parses it without loading any class of the module.
    private void generateDescriptorFile(ModuleRepresentation representation) {

        String path = ModuleDescriptor.DESCRIPTOR_FILE;

        String content = ModuleDescriptorCodec.encode(
                representation.id(),
                representation.version(),
                representation.apiVersion(),
                List.of(representation.exports()),
                representation.dependencies().stream()
                        .map(dependency -> new VersionedDependencyRequest<>(
                                dependency.id(),
                                dependency.link(),
                                dependency.order(),
                                dependency.version()
                        ))
                        .toList(),
                representation.repositories().stream()
                        .map(repository -> new RepositoryDeclaration(repository.id(), repository.url()))
                        .toList(),
                representation.libraries().stream()
                        .map(library -> new LibraryRequirement(library.coordinate(), library.scope()))
                        .toList()
        );

        try (FileWriter writer = context().fileFactory().createWriter(path)) {
            writer.open();
            writer.write(content);

        } catch (Exception ex) {
            throw new RuntimeException("failed to generate " + path + ".", ex);
        }

    }

}
