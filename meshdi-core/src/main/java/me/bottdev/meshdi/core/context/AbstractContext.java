package me.bottdev.meshdi.core.context;

import me.bottdev.kern.commons.key.TypedKey;
import me.bottdev.kern.dependency.DependencyRequest;
import me.bottdev.meshdi.api.BeanDependency;
import me.bottdev.meshdi.api.BeanRelation;
import me.bottdev.meshdi.api.Binding;
import me.bottdev.meshdi.api.Context;
import me.bottdev.meshdi.api.ContextState;
import me.bottdev.meshdi.api.InitializationStrategy;
import me.bottdev.meshdi.api.exceptions.*;
import me.bottdev.meshdi.api.exceptions.mesh.MeshAmbiguousLookupException;
import me.bottdev.meshdi.core.reflection.BeanInstantiator;
import me.bottdev.meshdi.core.reflection.SimpleBeanInstantiator;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public abstract class AbstractContext implements Context {

    protected volatile ContextState state = ContextState.CREATED;
    private final AtomicBoolean disposed = new AtomicBoolean(false);

    /// Cache of reflective instantiators for [#autowire(Class)].
    ///
    /// A [ClassValue] stores the entry inside the class itself, so this context never holds a strong
    /// reference to an autowired class and cannot pin the class loader of an unloaded module.
    private final ClassValue<BeanInstantiator<?>> autowireCache = new ClassValue<>() {
        @Override
        protected BeanInstantiator<?> computeValue(Class<?> implementation) {
            try {
                return new SimpleBeanInstantiator<>(implementation);
            } catch (BeanConstructorException ex) {
                throw new BeanAutowireException("Cannot autowire class " + implementation.getName(), ex);
            }
        }
    };

    protected void requireState(ContextState state) throws IllegalStateException {
        if (this.state != state)
            throw new IllegalStateException("Expected context state \"" + state + "\", but got \"" + this.state + "\".");
    }

    @Override
    public void start() throws ContextStartException {

        try {
            requireState(ContextState.CREATED);

            requireExternalDependencies();
            initializeEagerBindings();
            state = ContextState.STARTED;

        } catch (ContextStartException ex) {
            throw ex;

        } catch (BeanLifecycleException ex) {
            throw new ContextStartException("Failed to initialize eager entries.", ex);

        } catch (Exception ex) {
            throw new ContextStartException("Could not start context.", ex);

        }

    }

    /// Checks that every [BeanRelation#EXTERNAL] dependency can be found in another visible context.
    ///
    /// Dependencies of lazy beans are checked too, so a missing bean is reported now and not on first use.
    private void requireExternalDependencies() throws ContextStartException {
        List<String> problems = new ArrayList<>();
        for (Binding<?> binding : bindingManager().getBindings()) {
            for (DependencyRequest<TypedKey<?>> request : binding.getDependencies()) {
                if (!(request instanceof BeanDependency dependency)) continue;
                if (dependency.relation() != BeanRelation.EXTERNAL) continue;

                String problem = findRelationProblem(dependency);
                if (problem == null) continue;
                problems.add(binding.getKey() + " requires " + dependency.key() + ", " + problem);
            }
        }
        if (problems.isEmpty()) return;

        throw new ContextStartException("External dependencies of context \"" + id() + "\" cannot be used:\n - "
                + String.join("\n - ", problems));
    }

    /// @return why the bean is not where its relation says it is, or `null` if there is no problem.
    private String findRelationProblem(BeanDependency dependency) {
        return switch (dependency.relation()) {
            case REQUIRED, OPTIONAL -> null;
            case PROVIDED -> bindingManager().containsBinding(dependency.key())
                    ? null
                    : "which is not bound in this context";
            case EXTERNAL -> findExternalProblem(dependency.key());
        };
    }

    private String findExternalProblem(TypedKey<?> key) {
        if (bindingManager().containsBinding(key)) return "which is bound in this context and is not external";
        try {
            return resolver().getBinding(key) == null ? "which no visible context has" : null;

        } catch (MeshAmbiguousLookupException ex) {
            return "which several visible contexts have: " + String.join(", ", ex.getOwners());
        }
    }

    protected void initializeEagerBindings() throws BeanLifecycleException {
        for (Binding<?> binding : bindingManager().getBindings()) {
            if (binding.getInitializationStrategy() != InitializationStrategy.EAGER) continue;
            lifecycleManager().getOrCreate(binding, resolver());
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T autowire(Class<? extends T> implementation) {
        BeanInstantiator<T> instantiator = (BeanInstantiator<T>) autowireCache.get(implementation);

        for (DependencyRequest<TypedKey<?>> request : instantiator.getDependencies()) {
            if (!(request instanceof BeanDependency dependency)) continue;
            String problem = findRelationProblem(dependency);
            if (problem == null) continue;
            throw new BeanAutowireException("Cannot autowire class " + implementation.getName()
                    + ": it requires " + dependency.key() + ", " + problem);
        }

        try {
            return instantiator.instantiate(resolver());

        } catch (BeanCreationException ex) {
            throw new BeanAutowireException("Failed to instantiate " + implementation.getName(), ex);

        }
    }

    @Override
    public void dispose() {
        if (disposed.compareAndSet(false, true)) {
            onDispose();
            state = ContextState.DISPOSED;
        }
    }

    protected abstract void onDispose();

    @Override
    public boolean isDisposed() {
        return disposed.get();
    }


}
