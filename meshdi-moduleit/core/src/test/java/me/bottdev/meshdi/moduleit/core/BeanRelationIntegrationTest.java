package me.bottdev.meshdi.moduleit.core;

import me.bottdev.kern.commons.diagnostic.Diagnostic;
import me.bottdev.meshdi.core.mesh.DagContextMesh;
import me.bottdev.meshdi.moduleit.api.ModuleState;
import me.bottdev.meshdi.moduleit.api.diagnostic.ModuleStartDiagnostic;
import me.bottdev.meshdi.moduleit.core.library.MavenResolverLibraryLoader;
import me.bottdev.meshdi.moduleit.core.repository.LocalModuleRepository;
import me.bottdev.meshdi.moduleit.core.utils.TestModuleJarBuilder;
import me.bottdev.meshdi.moduleit.processor.ModuleMetaProcessor;
import me.bottdev.meshdi.processor.MeshdiMetaProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static me.bottdev.meshdi.moduleit.core.utils.ModuleFixtures.environment;
import static me.bottdev.meshdi.moduleit.core.utils.ModuleFixtures.realResolver;
import static org.assertj.core.api.Assertions.assertThat;

/// Starts two real module jars. A component of `beta` needs the class `alpha.Service`, which `alpha` exports.
public class BeanRelationIntegrationTest {

    @TempDir
    Path modulesDir;

    @TempDir
    Path librariesDir;

    final List<Diagnostic> diagnostics = Collections.synchronizedList(new ArrayList<>());

    /// Id of the module to which the host adds `alpha.Service`, or `null`.
    final AtomicReference<String> customizedModule = new AtomicReference<>();

    final DagContextMesh mesh = new DagContextMesh();
    MavenResolverLibraryLoader libraryLoader;
    SimpleModuleManager manager;

    @BeforeEach
    void setUp() {
        libraryLoader = MavenResolverLibraryLoader.builder().localRepository(librariesDir).build();
        manager = SimpleModuleManager.builder()
                .dependencyResolver(realResolver())
                .environment(environment(diagnostics, Set.of("me.bottdev.meshdi", "me.bottdev.kern")))
                .libraryLoader(libraryLoader)
                .contextMesh(mesh)
                .leakDetector(new AsyncModuleClassLoaderLeakDetector())
                .contextCustomizer((module, context) -> {
                    if (module.descriptor().id().equals(customizedModule.get())) {
                        context.construct(load(module.classLoader(), "alpha.Service"));
                    }
                })
                .build();
    }

    @AfterEach
    void tearDown() {
        libraryLoader.close();
    }

    @Test
    @DisplayName("EXTERNAL: a bean of another module is injected")
    void externalBeanIsInjected() throws Exception {
        install(true, "EXTERNAL");

        manager.startAll();

        assertThat(injectedService()).isNotNull().isSameAs(serviceOf("alpha"));
    }

    @Test
    @DisplayName("EXTERNAL: a module with a missing bean is rolled back, says why and can be started again")
    void missingExternalBeanFailsTheStart() throws Exception {
        install(false, "EXTERNAL");

        manager.startAll();

        assertThat(manager.getHandle("alpha").state()).isEqualTo(ModuleState.STARTED);
        assertThat(manager.getHandle("beta").state()).isEqualTo(ModuleState.START_FAILED);
        assertThat(manager.getHandle("beta").context()).isNull();
        assertThat(mesh.contains("beta")).isFalse();
        assertThat(diagnostics).noneMatch(ModuleStartDiagnostic.RollbackFailed.class::isInstance);
        assertThat(messagesOf(ModuleStartDiagnostic.ContextNotStarted.class)).singleElement().asString()
                .contains("beta.Consumer", "alpha.Service", "no visible context has");

        customizedModule.set("alpha");
        manager.stopAll();
        manager.startAll();

        assertThat(manager.getHandle("beta").state()).isEqualTo(ModuleState.STARTED);
        assertThat(injectedService()).isSameAs(serviceOf("alpha"));
    }

    @Test
    @DisplayName("PROVIDED: a bean from the context customizer is injected, also if another module has one")
    void providedBeanIsInjected() throws Exception {
        customizedModule.set("beta");
        install(true, "PROVIDED");

        manager.startAll();

        assertThat(injectedService()).isNotNull().isSameAs(serviceOf("beta")).isNotSameAs(serviceOf("alpha"));
    }

    @Test
    @DisplayName("PROVIDED: a bean of another module is not used instead of a missing one")
    void providedBeanIsNotTakenFromAnotherModule() throws Exception {
        install(true, "PROVIDED");

        manager.startAll();

        assertThat(manager.getHandle("alpha").state()).isEqualTo(ModuleState.STARTED);
        assertThat(manager.getHandle("beta").state()).isEqualTo(ModuleState.START_FAILED);
        assertThat(messagesOf(ModuleStartDiagnostic.BuildFailed.class)).singleElement().asString()
                .contains("beta.Consumer", "alpha.Service", "not bound in context \"beta\"");
    }

    private void install(boolean serviceIsComponent, String relation) throws Exception {
        Path alpha = builder()
                .withSource("alpha.Service", """
                        package alpha;

                        %s
                        @me.bottdev.meshdi.moduleit.api.annotations.Module(
                                id = "alpha", version = "1.0.0", exports = "alpha")
                        public class Service {}
                        """.formatted(serviceIsComponent ? "@me.bottdev.meshdi.api.annotations.Component" : ""))
                .buildTo(modulesDir, "alpha.jar");

        builder().withClasspath(alpha)
                .withSource("beta.Consumer", """
                        package beta;

                        import alpha.Service;
                        import me.bottdev.meshdi.api.BeanRelation;
                        import me.bottdev.meshdi.api.InitializationStrategy;
                        import me.bottdev.meshdi.api.annotations.Component;
                        import me.bottdev.meshdi.api.annotations.Dependency;
                        import me.bottdev.meshdi.moduleit.api.annotations.DependsOn;
                        import me.bottdev.meshdi.moduleit.api.annotations.Module;

                        @Module(id = "beta", version = "1.0.0", dependencies = @DependsOn(id = "alpha"))
                        @Component(init = InitializationStrategy.EAGER)
                        public class Consumer {

                            public final Service service;

                            public Consumer(@Dependency(relation = BeanRelation.%s) Service service) {
                                this.service = service;
                            }

                        }
                        """.formatted(relation))
                .buildTo(modulesDir, "beta.jar");

        manager.resolve(new LocalModuleRepository(modulesDir));
        manager.prepareAll().join();
        manager.loadAll();
    }

    private static TestModuleJarBuilder builder() {
        return TestModuleJarBuilder.withProcessors(new MeshdiMetaProcessor(), new ModuleMetaProcessor());
    }

    private List<String> messagesOf(Class<? extends Diagnostic> type) {
        return diagnostics.stream().filter(type::isInstance).map(Diagnostic::message).toList();
    }

    /// @return the service that MeshDI passed to the constructor of `beta.Consumer`.
    private Object injectedService() throws Exception {
        Class<?> consumer = load(manager.getHandle("beta").classLoader(), "beta.Consumer");
        return consumer.getField("service").get(manager.getHandle("beta").context().get(consumer));
    }

    private Object serviceOf(String moduleId) {
        return manager.getHandle(moduleId).context().get(load(manager.getHandle("alpha").classLoader(), "alpha.Service"));
    }

    private static Class<?> load(ClassLoader loader, String name) {
        try {
            return loader.loadClass(name);
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException(ex);
        }
    }

}
