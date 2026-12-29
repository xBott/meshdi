package me.bottdev.meshdi.core;

import me.bottdev.kern.dependency.DependOrder;
import me.bottdev.kern.dependency.DependencyLink;
import me.bottdev.meshdi.api.BeanDependency;
import me.bottdev.meshdi.api.BeanRelation;
import me.bottdev.meshdi.api.Context;
import me.bottdev.meshdi.api.ContextBuilder;
import me.bottdev.meshdi.api.MeshRegistration;
import me.bottdev.meshdi.api.annotations.Dependency;
import me.bottdev.meshdi.api.exceptions.BeanAutowireException;
import me.bottdev.meshdi.api.exceptions.ContextBuildException;
import me.bottdev.meshdi.api.exceptions.ContextStartException;
import me.bottdev.meshdi.core.bindings.FactoryBinding;
import me.bottdev.meshdi.core.builders.SimpleContextBuilder;
import me.bottdev.meshdi.core.mesh.DagContextMesh;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static me.bottdev.kern.commons.key.KeyUtils.key;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/// How a context treats every [BeanRelation], alone and in a real mesh.
class BeanRelationTest {

    static class Repository {}

    static class Config {}

    record ExternalService(@Dependency(relation = BeanRelation.EXTERNAL) Repository repository) {}

    record ProvidedService(
            @Dependency(relation = BeanRelation.PROVIDED) Repository repository,
            @Dependency(relation = BeanRelation.PROVIDED) Config config
    ) {}

    final DagContextMesh mesh = new DagContextMesh();

    @AfterEach
    void tearDown() {
        mesh.dispose();
    }

    private static SimpleContextBuilder context(String id) {
        return new SimpleContextBuilder().id(id);
    }

    private Context register(ContextBuilder builder, String... sees) throws Exception {
        return mesh.register(new MeshRegistration(builder.build(), List.of(sees)));
    }

    @Nested
    class Provided {

        @Test
        @DisplayName("a provided bean of the same context is injected")
        void injectedWhenBound() throws Exception {
            Context context = context("ctx")
                    .construct(ProvidedService.class)
                    .construct(Repository.class)
                    .construct(Config.class)
                    .build();

            assertThat(context.get(ProvidedService.class).repository()).isSameAs(context.get(Repository.class));
        }

        @Test
        @DisplayName("the build fails and its message lists every missing bean")
        void missingFailsTheBuild() {
            assertThatThrownBy(() -> context("ctx").construct(ProvidedService.class).build())
                    .isInstanceOf(ContextBuildException.class)
                    .hasMessageContaining("\"ctx\"")
                    .hasMessageContaining(ProvidedService.class.getName())
                    .hasMessageContaining(Repository.class.getName())
                    .hasMessageContaining(Config.class.getName());
        }

        @Test
        @DisplayName("autowire does not take a provided bean from another context")
        void autowireDoesNotUseTheMesh() throws Exception {
            register(context("root").construct(Repository.class).construct(Config.class));
            Context child = register(context("child"), "root");

            assertThatThrownBy(() -> child.autowire(ProvidedService.class))
                    .isInstanceOf(BeanAutowireException.class)
                    .hasMessageContaining("not bound in this context");
        }

    }

    @Nested
    class External {

        @Test
        @DisplayName("a bean of a visible context is injected")
        void injectedFromVisibleContext() throws Exception {
            Context root = register(context("root").construct(Repository.class));
            Context child = register(context("child").construct(ExternalService.class), "root");

            root.start();
            child.start();

            assertThat(child.get(ExternalService.class).repository()).isSameAs(root.get(Repository.class));
        }

        @Test
        @DisplayName("a context without a mesh does not start")
        void withoutMeshFailsTheStart() throws Exception {
            Context context = context("ctx").construct(ExternalService.class).build();

            assertThatThrownBy(context::start)
                    .isInstanceOf(ContextStartException.class)
                    .hasMessageContaining("no visible context has");
        }

        @Test
        @DisplayName("a missing bean of a lazy bean fails the start before any eager bean is created")
        void missingFailsTheStartBeforeEagerBeans() throws Exception {
            AtomicBoolean created = new AtomicBoolean();
            register(context("stranger").construct(Repository.class));
            register(context("root"));
            Context child = register(context("child")
                    .construct(ExternalService.class)
                    .factory(key(Config.class), binding -> binding.eager().factory(_ -> {
                        created.set(true);
                        return new Config();
                    })), "root");

            assertThatThrownBy(child::start)
                    .isInstanceOf(ContextStartException.class)
                    .hasMessageContaining(ExternalService.class.getName())
                    .hasMessageContaining(Repository.class.getName())
                    .hasMessageContaining("no visible context has");
            assertThat(created).isFalse();
        }

        @Test
        @DisplayName("a bean of the same context is not external")
        void localFailsTheStart() throws Exception {
            register(context("root").construct(Repository.class));
            Context child = register(
                    context("child").construct(ExternalService.class).construct(Repository.class), "root"
            );

            assertThatThrownBy(child::start)
                    .isInstanceOf(ContextStartException.class)
                    .hasMessageContaining("is bound in this context");
        }

        @Test
        @DisplayName("every problem is listed, also a bean that several contexts have")
        void ambiguousFailsTheStart() throws Exception {
            register(context("one").construct(Repository.class));
            register(context("two").construct(Repository.class));
            Context child = register(context("child")
                    .construct(ExternalService.class)
                    .factory(key(String.class), binding -> binding
                            .dependsOn(key(Config.class), BeanRelation.EXTERNAL)
                            .factory(_ -> "value")), "one", "two");

            assertThatThrownBy(child::start)
                    .isInstanceOf(ContextStartException.class)
                    .hasMessageContaining("several visible contexts have: ")
                    .hasMessageContaining("one")
                    .hasMessageContaining("two")
                    .hasMessageContaining(Config.class.getName());
        }

        @Test
        @DisplayName("a missing bean is never injected as null")
        void neverNull() throws Exception {
            Context context = context("ctx").construct(ExternalService.class).build();

            assertThatThrownBy(() -> context.get(ExternalService.class)).isInstanceOf(RuntimeException.class);
        }

    }

    @Test
    @DisplayName("the deprecated link maps to the relation with the same meaning")
    @SuppressWarnings("deprecation")
    void deprecatedLink() throws Exception {
        FactoryBinding<String> binding = FactoryBinding.builder(key(String.class))
                .dependsOn(key(Repository.class), DependencyLink.OPTIONAL, DependOrder.AFTER)
                .dependsOn(key(Config.class), DependencyLink.REQUIRED, DependOrder.BEFORE)
                .factory(_ -> "value")
                .build();

        assertThat(binding.getDependencies()).containsExactly(
                new BeanDependency(key(Repository.class), BeanRelation.OPTIONAL, DependOrder.AFTER),
                new BeanDependency(key(Config.class), BeanRelation.REQUIRED, DependOrder.BEFORE)
        );
    }

}
