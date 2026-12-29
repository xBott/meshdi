package me.bottdev.meshdi.moduleit.core;

import me.bottdev.kern.commons.diagnostic.Diagnostic;
import me.bottdev.meshdi.api.BeanLifecycleEventType;
import me.bottdev.meshdi.api.exceptions.DuplicateBindingException;
import me.bottdev.meshdi.core.builders.SimpleContextBuilder;
import me.bottdev.meshdi.core.mesh.DagContextMesh;
import me.bottdev.meshdi.moduleit.api.ModuleContextCustomizer;
import me.bottdev.meshdi.moduleit.api.ModuleState;
import me.bottdev.meshdi.moduleit.api.diagnostic.ModuleStartDiagnostic;
import me.bottdev.meshdi.moduleit.api.diagnostic.ModuleUnloadDiagnostic;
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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static me.bottdev.kern.commons.key.KeyUtils.key;
import static me.bottdev.meshdi.moduleit.core.utils.ModuleFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

/// Starts real module jars whose components need a bean that only the host's [ModuleContextCustomizer] provides.
public class ModuleContextCustomizerIntegrationTest {

    /// Host service that exists once per module and reads a file from the jar of that module.
    public record ModuleConfig(String moduleId, String name) {

        static ModuleConfig read(String moduleId, ClassLoader loader) {
            try (InputStream in = loader.getResourceAsStream("name.txt")) {
                return new ModuleConfig(moduleId, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }

    }

    @TempDir
    Path modulesDir;

    @TempDir
    Path librariesDir;

    final List<Diagnostic> diagnostics = Collections.synchronizedList(new ArrayList<>());
    final List<String> events = Collections.synchronizedList(new ArrayList<>());

    MavenResolverLibraryLoader libraryLoader;

    @BeforeEach
    void setUp() {
        libraryLoader = MavenResolverLibraryLoader.builder().localRepository(librariesDir).build();
    }

    @AfterEach
    void tearDown() {
        libraryLoader.close();
    }

    @Test
    @DisplayName("Every module gets its own bean, also when one module depends on another")
    void everyModuleGetsItsOwnBean() throws Exception {
        moduleJar("alpha", "");
        moduleJar("beta", ", dependencies = @DependsOn(id = \"alpha\")");
        SimpleModuleManager manager = loaded(configCustomizer());

        manager.startAll();

        assertThat(consumedConfig(manager, "alpha")).isEqualTo(new ModuleConfig("alpha", "file of alpha"));
        assertThat(consumedConfig(manager, "beta")).isEqualTo(new ModuleConfig("beta", "file of beta"));
    }

    @Test
    @DisplayName("Beans are destroyed on stop, created again on start and do not leak the module")
    void beansFollowTheLifecycleOfTheModule() throws Exception {
        moduleJar("alpha", "");
        SimpleModuleManager manager = loaded(configCustomizer());

        manager.startAll();
        manager.stopAll();
        manager.startAll();
        manager.stopAll();
        manager.unloadAll().join();

        assertThat(events).containsExactly("create alpha", "destroy alpha", "create alpha", "destroy alpha");
        assertThat(manager.getHandles()).isEmpty();
        assertThat(diagnostics)
                .filteredOn(ModuleUnloadDiagnostic.class::isInstance)
                .extracting(Diagnostic::type)
                .contains("module_unload_freed");
    }

    @Test
    @DisplayName("A failing customizer fails only its module, which can be started again")
    void failingCustomizerFailsOnlyItsModule() throws Exception {
        moduleJar("alpha", "");
        moduleJar("beta", "");
        AtomicBoolean broken = new AtomicBoolean(true);
        ModuleContextCustomizer config = configCustomizer();
        SimpleModuleManager manager = loaded((module, context) -> {
            // No message on purpose: a diagnostic must cope with it.
            if (broken.get() && module.descriptor().id().equals("alpha")) throw new IllegalStateException();
            config.customize(module, context);
        });

        manager.startAll();

        assertThat(manager.getHandle("alpha").state()).isEqualTo(ModuleState.START_FAILED);
        assertThat(manager.getHandle("beta").state()).isEqualTo(ModuleState.STARTED);
        ModuleStartDiagnostic.CustomizationFailed failure = customizationFailure();
        assertThat(failure.id()).isEqualTo("alpha");
        assertThat(failure.cause()).isInstanceOf(IllegalStateException.class);
        assertThat(failure.details()).containsEntry("module_id", "alpha");

        broken.set(false);
        manager.startAll();

        assertThat(manager.getHandle("alpha").state()).isEqualTo(ModuleState.STARTED);
    }

    @Test
    @DisplayName("Binding a key of the module again fails its start")
    void duplicateBindingFailsTheStart() throws Exception {
        moduleJar("alpha", "");
        SimpleModuleManager manager = loaded((module, context) -> {
            Class<?> consumer = consumerClass(module.classLoader(), "alpha");
            context.construct(consumer);
        });

        manager.startAll();

        assertThat(manager.getHandle("alpha").state()).isEqualTo(ModuleState.START_FAILED);
        assertThat(customizationFailure().cause()).isInstanceOf(DuplicateBindingException.class);
    }

    @Test
    @DisplayName("The customizer cannot change the id of the context")
    void customizerCannotChangeTheContextId() throws Exception {
        moduleJar("alpha", "");
        ModuleContextCustomizer config = configCustomizer();
        SimpleModuleManager manager = loaded((module, context) -> {
            config.customize(module, context);
            context.id("other");
        });

        manager.startAll();

        assertThat(manager.getHandle("alpha").context().id()).isEqualTo("alpha");
    }

    @Test
    @DisplayName("Virtual modules are not customized")
    void virtualModulesAreNotCustomized() throws Exception {
        SimpleModuleManager manager = manager((_, _) -> events.add("customized"));
        manager.resolve(new VirtualModuleRepository(
                new VirtualModuleHandle(descriptor("host"), new SimpleContextBuilder().id("host").build())
        ));
        manager.prepareAll().join();
        manager.loadAll();

        manager.startAll();

        assertThat(manager.getHandle("host").state()).isEqualTo(ModuleState.STARTED);
        assertThat(events).isEmpty();
    }

    private ModuleContextCustomizer configCustomizer() {
        return (module, context) -> {
            String id = module.descriptor().id();
            context.factory(key(ModuleConfig.class), binding -> binding
                    .eventHandler(BeanLifecycleEventType.PRE_DESTROY, config -> events.add("destroy " + config.moduleId()))
                    .factory(_ -> {
                        events.add("create " + id);
                        return ModuleConfig.read(id, module.classLoader());
                    }));
        };
    }

    private SimpleModuleManager manager(ModuleContextCustomizer customizer) {
        return SimpleModuleManager.builder()
                .dependencyResolver(realResolver())
                .environment(environment(diagnostics, Set.of("me.bottdev.meshdi", "me.bottdev.kern")))
                .libraryLoader(libraryLoader)
                .contextMesh(new DagContextMesh())
                .leakDetector(new AsyncModuleClassLoaderLeakDetector())
                .contextCustomizer(customizer)
                .build();
    }

    private SimpleModuleManager loaded(ModuleContextCustomizer customizer) throws Exception {
        SimpleModuleManager manager = manager(customizer);
        manager.resolve(new LocalModuleRepository(modulesDir));
        manager.prepareAll().join();
        manager.loadAll();
        return manager;
    }

    private ModuleStartDiagnostic.CustomizationFailed customizationFailure() {
        return diagnostics.stream()
                .filter(ModuleStartDiagnostic.CustomizationFailed.class::isInstance)
                .map(ModuleStartDiagnostic.CustomizationFailed.class::cast)
                .findFirst()
                .orElseThrow();
    }

    /// @return the config that MeshDI passed to the constructor of the module's eager component.
    private static ModuleConfig consumedConfig(SimpleModuleManager manager, String id) throws Exception {
        Class<?> consumer = consumerClass(manager.getHandle(id).classLoader(), id);
        Object bean = manager.getHandle(id).context().get(consumer);
        return (ModuleConfig) consumer.getField("config").get(bean);
    }

    private static Class<?> consumerClass(ClassLoader loader, String id) {
        try {
            return loader.loadClass(id + ".Consumer");
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /// Builds a module with an eager component that needs a [ModuleConfig], and a file at the root of the jar.
    private void moduleJar(String id, String moduleOptions) throws IOException {
        Path jar = TestModuleJarBuilder.withProcessors(new MeshdiMetaProcessor(), new ModuleMetaProcessor())
                .withSource(id + ".Consumer", """
                        package %1$s;

                        import me.bottdev.kern.dependency.DependencyLink;
                        import me.bottdev.meshdi.api.InitializationStrategy;
                        import me.bottdev.meshdi.api.annotations.Component;
                        import me.bottdev.meshdi.api.annotations.Dependency;
                        import me.bottdev.meshdi.moduleit.api.annotations.DependsOn;
                        import me.bottdev.meshdi.moduleit.api.annotations.Module;
                        import me.bottdev.meshdi.moduleit.core.ModuleContextCustomizerIntegrationTest.ModuleConfig;

                        @Module(id = "%1$s", version = "1.0.0"%2$s)
                        @Component(init = InitializationStrategy.EAGER)
                        public class Consumer {

                            public final ModuleConfig config;

                            public Consumer(@Dependency(link = DependencyLink.OPTIONAL) ModuleConfig config) {
                                this.config = config;
                            }

                        }
                        """.formatted(id, moduleOptions))
                .buildTo(modulesDir, id + ".jar");

        try (FileSystem jarFiles = FileSystems.newFileSystem(jar)) {
            Files.writeString(jarFiles.getPath("/name.txt"), "file of " + id);
        }
    }

}
