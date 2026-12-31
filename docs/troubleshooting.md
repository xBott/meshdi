---
title: Troubleshooting
sidebar_position: 5
description: Common errors of MeshDI, what they mean and how to fix them.
---

# Troubleshooting

## Compile errors

### Missing dependency: 'A' requires 'B', which does not exist

No component of **this project** has the key `B`. Check these causes:

- `B` has no `@Component`.
- `B` is an interface. Components are registered [under their own class](guides/components.md#inject-an-interface) only.
- `B` has a qualifier, and the parameter does not, or the other way round.
- `B` comes from another project, another module or a manual binding. See [the next section](#a-bean-from-outside-the-project).

### A bean from outside the project

The processor sees only the components of the project that it compiles, so it reports every other bean as missing. Say [where the bean comes from](guides/components.md#where-a-dependency-comes-from):

```java
public Welcome(
        @Dependency(relation = BeanRelation.EXTERNAL) Greeter greeter,   // from another module or context
        @Dependency(relation = BeanRelation.PROVIDED) ModuleConfig config // from a manual binding or the host
) {
}
```

A bean of another module also needs `@DependsOn` on that module.

`BeanRelation` is available since version `0.2.0`. In `0.1.0`, use `@Dependency(link = DependencyLink.OPTIONAL)`.

### 'A' requires 'B' as EXTERNAL, but it is a component of this project

The same message exists for `PROVIDED`. `B` is a component of the project that you compile, so remove `relation` or use `REQUIRED`.

### Circular dependency

Two or more components need each other, so none can be created first. Move the shared part into a third component. If one of them needs the other only later, let it request the bean from the context at that moment.

### Has multiple constructors without @Inject

Add `@Inject` to exactly one constructor.

### Couldn't make a guess for int

A constructor of a component has a primitive parameter. Use the wrapper class, such as `Integer`.

### Unreported exception in a generated class

A constructor of a component throws a checked exception. Catch it in the constructor, or do the work in a `POST_CONSTRUCT` method, which can throw it. `...has private access` in a generated class means that the constructor is private.

### Incompatible types: Module cannot be converted to Annotation

Java took `java.lang.Module`. Import `me.bottdev.meshdi.moduleit.api.annotations.Module` by name.

### Module "..." has no version

Set `version` in `@Module`. With the [Gradle plugin](guides/modules/gradle-plugin.md#version-of-the-module) you can set the version of the Gradle project instead.

### Module version has incorrect format

Use a full version, such as `1.0.0`. `1.0` and `1.x` are not valid.

## Errors when the application runs

### No binding found for ...

`context.get` did not find the bean.

- If **all** components are missing, the annotation processor did not run. Add `annotationProcessor("me.bottdev:meshdi-processor:0.2.0")` to the project that has the components.
- If some are missing in a fat jar, [merge the service files](guides/annotation-processor.md#several-projects-and-fat-jars).
- If the bean belongs to another context of a mesh, use the context that [`mesh.register` returned](guides/mesh.md#connect-two-contexts), not the original one.
- If the context is disposed, all beans are gone.

### External dependencies of context "..." cannot be used

The context or module has `EXTERNAL` dependencies that it cannot get. The message lists each one with the reason:

- `no visible context has`: the other module is not in `@DependsOn`, or its class is not a component.
- `is bound in this context`: the bean is not external. Use `PROVIDED` for a manual binding.
- `several visible contexts have`: see [below](#key--is-bound-by-several-visible-contexts).

### Provided dependencies are not bound in context "..."

The context or module has `PROVIDED` dependencies that nobody added. Add them with a [manual binding](guides/bindings.md#combine-with-components) or, for modules, with a [context customizer](guides/modules/api-packages.md#add-a-bean-to-every-module). If the bean belongs to another module, use `EXTERNAL`.

### Failed to load bean definitions

A generated definition could not be loaded. The usual cause is a component that is a nested class. Move it to its own file. In a module, a class that the component needs may also be missing. The cause of the exception names it.

### Binding for key ... is already registered

The key is bound twice, for example by a component and by a manual binding. Remove one, or use [`override`](guides/bindings.md#replace-a-binding).

### Key ... is bound by several visible contexts

Several contexts or modules have a bean with this key. Add a qualifier to one of them, or remove a dependency that you do not need.

### Expected context state "CREATED", but got "STARTED"

`start()` was called twice. A context can be started once.

## Module errors

### No modules are found

- The folder is relative to the folder in which the application runs. If it does not exist, it is created and is empty.
- A jar without `META-INF/meshdi-module` is ignored without a message. Add `meshdi-moduleit-processor` to the module.

### Module dependency resolution has failed

A new module needs a module that is missing or has the wrong version. **None** of the modules that were found together is resolved. The message lists every problem, such as:

```text
 - VersionMismatch[dependentKey=welcome, dependencyKey=greeter, required=>=3.0.0, actual=1.2.0]
 - Missing[dependent=welcome, missingKey=clock]
```

Add or update the missing module, or remove the one that needs it.

### Candidate ... has an invalid module descriptor

- `invalid version`: use a full version in `@Module`, such as `1.0.0`. Since `0.2.0` the compiler reports this mistake.
- `has no 'format' entry`: the module was built with a version before 0.1.0. Build it again.

### Failed to start context of module

The message often shows only a class name, such as `com/example/greeter/Greeter`. This means that the module could not find that class. Check that:

- the class is from a module that is in `@DependsOn`
- the other module has the package in `exports`. Subpackages must be listed too
- a class of the host is in [`apiPackages`](guides/modules/api-packages.md)
- a library is declared with [`@Library`](guides/modules/libraries.md)

Otherwise an eager component threw an error. Print the whole diagnostic with its `cause()` to see it.

### Context "..." does not exist in a mesh

A module was started before a module that it depends on. This happens after `start(id, ModuleSelectors.CASCADE)`, which [misses some dependencies](guides/modules/unloading.md#prepare-load-or-start-one-module) in 0.1.0 and 0.2.0. Use `startAll()`.

### Repository ... is not used

The module declares a repository for a shared library. Make the library `ISOLATED`, or add the repository to the host. A repository that does not use `https` is never used.

### SLF4J: No SLF4J providers were found

The library loader uses SLF4J for logging, and your application has no logger. This is harmless. Add a logger, such as `org.slf4j:slf4j-simple`, to remove the message.

## Module leaks

### Module classloader leaked in JVM heap

The module was unloaded, but something still uses one of its objects. Usually it is a thread that still runs, a listener, or a field of the host. [Leak diagnostics](guides/modules/leaks.md) shows how to find it.

### Threads started by module "..." are still running after unload

The module, or a library that it uses, started threads that still run. They took over the class loader of the module as their [context class loader](guides/modules/leaks.md#threads-and-the-context-class-loader), and MeshDI replaced it so that the module can be freed.

If the next message says that the module was freed, nothing is lost, but the threads still run. If it says that the module leaked, the threads run code of the module. In both cases, stop them in a `PRE_DESTROY` method.
