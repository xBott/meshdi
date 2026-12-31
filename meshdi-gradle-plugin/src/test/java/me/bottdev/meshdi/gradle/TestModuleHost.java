package me.bottdev.meshdi.gradle;

import me.bottdev.kern.commons.diagnostic.Diagnostic;
import me.bottdev.kern.commons.diagnostic.DiagnosticSink;
import me.bottdev.kern.commons.diagnostic.DiagnosticSinkFactory;
import me.bottdev.kern.dependency.versioned.graph.GraphStatefulVersionedDependencyResolver;
import me.bottdev.kern.struct.algorithms.cycle.SimpleCycleDetector;
import me.bottdev.kern.struct.algorithms.sort.KahnSorter;
import me.bottdev.meshdi.core.mesh.DagContextMesh;
import me.bottdev.meshdi.moduleit.api.ModuleManager;
import me.bottdev.meshdi.moduleit.api.library.RepositoryDeclaration;
import me.bottdev.meshdi.moduleit.core.AsyncModuleClassLoaderLeakDetector;
import me.bottdev.meshdi.moduleit.core.SimpleModuleExportRegistry;
import me.bottdev.meshdi.moduleit.core.SimpleModuleLoadEnvironment;
import me.bottdev.meshdi.moduleit.core.SimpleModuleManager;
import me.bottdev.meshdi.moduleit.core.library.MavenResolverLibraryLoader;
import me.bottdev.meshdi.moduleit.core.repository.LocalModuleRepository;
import org.semver4j.Semver;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/// Loads and starts the module jars of a directory like an application does.
final class TestModuleHost {

    private TestModuleHost() {}

    /// @return the id and the state of every module after the start
    /// @param repository the only repository of the application
    static List<String> start(Path modules, Path libraries, Path repository) throws Exception {
        try (MavenResolverLibraryLoader loader = MavenResolverLibraryLoader.builder()
                .localRepository(libraries)
                .repository(new RepositoryDeclaration("test", repository.toUri().toString()))
                .build()) {

            ModuleManager manager = SimpleModuleManager.builder()
                    .dependencyResolver(new GraphStatefulVersionedDependencyResolver<>(
                            new KahnSorter(new SimpleCycleDetector())))
                    .environment(SimpleModuleLoadEnvironment.builder()
                            .apiVersion(Semver.parse("1.0.0"))
                            .apiLoader(TestModuleHost.class.getClassLoader())
                            .apiPackages(Set.of("me.bottdev.meshdi", "me.bottdev.kern"))
                            .exportRegistry(new SimpleModuleExportRegistry())
                            .diagnosticSinkFactory(new DiagnosticSinkFactory() {
                                @Override
                                public <D extends Diagnostic> DiagnosticSink<D> create() {
                                    return DiagnosticSink.forwarding(System.out::println);
                                }
                            })
                            .build())
                    .libraryLoader(loader)
                    .contextMesh(new DagContextMesh())
                    .leakDetector(new AsyncModuleClassLoaderLeakDetector())
                    .build();

            manager.resolve(new LocalModuleRepository(modules));
            manager.prepareAll().join();
            manager.loadAll();
            manager.startAll();
            List<String> states = manager.getHandles().stream()
                    .map(handle -> handle.descriptor().id() + " " + handle.state())
                    .toList();
            manager.stopAll();
            manager.unloadAll().join();
            return states;
        }
    }

}
