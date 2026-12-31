---
title: Reference
sidebar_position: 4
description: Annotations, options, states and packages of MeshDI on one page.
---

# Reference

## Component annotations

### `@Component`

Marks a class as a component. [Guide](guides/components.md)

| Option | Type | Default | Meaning |
|---|---|---|---|
| `qualifier` | `String` | none | Second part of the key |
| `init` | `InitializationStrategy` | `LAZY` | `LAZY`: created on first use. `EAGER`: created when the context starts |
| `scope` | `ScopeType` | `SINGLETON` | `SINGLETON`: one instance. `PROTOTYPE`: a new instance for each request |

### `@Inject`

Marks the constructor that MeshDI uses. Needed only if there are several.

### `@Dependency`

Configures a constructor parameter.

| Option | Type | Default | Meaning |
|---|---|---|---|
| `qualifier` | `String` | none | Qualifier of the bean |
| `relation` | `BeanRelation` | `REQUIRED` | [Where the bean comes from](guides/components.md#where-a-dependency-comes-from): `REQUIRED`, `OPTIONAL`, `EXTERNAL` or `PROVIDED`. Since `0.2.0`, replaces `link` |
| `order` | `DependOrder` | `AFTER` | Position of this component relative to the dependency when both are eager |

### `@OnLifecycleEvent`

Marks a method that runs on a lifecycle event.

| Option | Type | Default | Meaning |
|---|---|---|---|
| `value` | `BeanLifecycleEventType` | `POST_CONSTRUCT` | `POST_CONSTRUCT`: after the constructor. `PRE_DESTROY`: when the context is disposed |

## Module annotations

### `@Module`

Declares a module, once in a project. [Guide](guides/modules/index.md)

| Option | Type | Default | Meaning |
|---|---|---|---|
| `id` | `String` | id of the build | Unique id. Required without the [Gradle plugin](#gradle-plugin) |
| `version` | `String` | version of the build | Full version, such as `1.0.0`. Required without the [Gradle plugin](#gradle-plugin) |
| `apiVersion` | `String` | range of the build, or `*` | Range of application versions that the module works with |
| `dependencies` | `@DependsOn[]` | none | Modules that this one uses |
| `exports` | `String[]` | none | Packages that dependent modules can use, without subpackages |
| `repositories` | `@Repository[]` | none | Repositories for isolated libraries of this module |
| `libraries` | `@Library[]` | none | Libraries that the module needs |

### `@DependsOn`

| Option | Type | Default | Meaning |
|---|---|---|---|
| `id` | `String` | required | Id of the other module |
| `version` | `String` | `*` | Accepted versions, such as `>=1.0.0 <2.0.0` |
| `link` | `DependencyLink` | `REQUIRED` | `OPTIONAL`: this module also works without the other one |
| `order` | `DependOrder` | `AFTER` | `AFTER`: this module starts after the other one |

### `@Library`

| Option | Type | Default | Meaning |
|---|---|---|---|
| `value` | `String` | required | Maven coordinate, such as `com.google.code.gson:gson:2.11.0` |
| `scope` | `LibraryScope` | `SHARED` | `SHARED`: one copy for all modules. `ISOLATED`: only for this module |

### `@Repository`

| Option | Type | Default | Meaning |
|---|---|---|---|
| `id` | `String` | required | Name of the repository |
| `url` | `String` | required | Address, must use `https` |

## Gradle plugin

`me.bottdev.meshdi.module`, since `0.2.0`. [Guide](guides/modules/gradle-plugin.md)

| Name | Kind | Meaning |
|---|---|---|
| `moduleDependency` | Configuration | Other modules that this one uses |
| `sharedLibrary` | Configuration | Libraries that all modules share |
| `isolatedLibrary` | Configuration | Libraries only for this module |
| `library(library, scope)` | Function in `dependencies` | Adds to one of the two. Without a scope the library is shared |
| `meshdi.id` | Option | Id of the module. Since `0.3.0` |
| `meshdi.moduleVersion` | Option | Version of the module. Default is the version of the project. Since `0.3.0` |
| `meshdi.exports(packages)` | Function | Packages that other modules can use. Since `0.3.0` |
| `meshdi.apiVersion` | Option | Range of application versions. Since `0.3.0` |
| `meshdi.dependsOn(id, version, link, order)` | Function | Declares a dependency on a module, like `@DependsOn`. Only the id is required. Since `0.3.0` |
| `meshdi.repository(id, url)` | Function | Adds a repository for isolated libraries |
| `meshdi.version` | Option | Version of MeshDI. Default is the version of the plugin |
| `moduleBuildInfo` | Task | Writes the values of the build for the annotation processor. Runs before `compileJava` |

## Context builder

`SimpleContextBuilder`, also returned by `SimpleContextBootstrap.bootstrap(classLoader)`. [Guide](guides/bindings.md)

| Method | Meaning |
|---|---|
| `id(id)` | Name of the context. Required |
| `constant(key, value)` | Registers an existing object |
| `factory(key, config)` | Registers a bean that your code creates |
| `construct(key, config)`, `construct(type)` | Registers a bean that is created with its constructor |
| `binding(builder)` | Registers a binding builder |
| `override(builder)` | The same, but replaces an existing binding |
| `merge(builder)` | Adds all bindings of another builder |
| `destroyFailureSink(sink)` | Receives errors of beans that fail to be destroyed. By default they are logged |
| `lifecycleManager(manager)` | Replaces the lifecycle manager. Removes a sink that was set before |
| `build()` | Checks the bindings and creates the context |

Options of `factory` and `construct`:

| Method | Meaning |
|---|---|
| `lazy()`, `eager()` | When the bean is created. Default is `lazy()` |
| `singleton()`, `prototype()` | Scope. Default is `singleton()` |
| `eventHandler(type, handler)` | Runs on a lifecycle event |
| `factory(factory)` | Only for `factory`. The code that creates the bean. Required |
| `dependsOn(key, relation, order)` | Only for `factory`. A bean that the factory uses |
| `implementation(type)` | Only for `construct`. The class to create. Default is the class of the key |

## Module environment

`SimpleModuleLoadEnvironment.builder()`. All options are required. [Guide](guides/modules/loading.md)

| Option | Meaning |
|---|---|
| `apiVersion` | Version of the application, compared with `apiVersion` of the modules |
| `apiLoader` | Class loader that has the API classes, usually that of the application |
| `apiPackages` | Packages of the host that modules can use, with subpackages. Must include `me.bottdev.meshdi` and `me.bottdev.kern` |
| `exportRegistry` | Stores exported packages. Use `new SimpleModuleExportRegistry()` |
| `diagnosticSinkFactory` | Creates the receivers of diagnostics |

## Module manager

`SimpleModuleManager.builder()`

| Option | Required | Meaning |
|---|---|---|
| `environment` | yes | See above |
| `libraryLoader` | yes | Downloads libraries |
| `contextMesh` | yes | Mesh for the contexts of the modules. Use `new DagContextMesh()` |
| `dependencyResolver` | yes | Sorts modules by their dependencies |
| `leakDetector` | yes | [Checks](guides/modules/leaks.md) that unloaded modules are freed |
| `leakCheckTimeout` | no | How long an unload waits for this check. Default is 10 seconds |
| `contextCustomizer` | no | Adds beans of the host to the context of every module. Since `0.2.0`. [Guide](guides/modules/api-packages.md#add-a-bean-to-every-module) |

## Library loader

`MavenResolverLibraryLoader.builder()`. [Guide](guides/modules/libraries.md)

| Option | Required | Meaning |
|---|---|---|
| `localRepository` | yes | Folder for downloaded libraries |
| `repository` | no | Adds a Maven repository. Can be called several times |
| `offline` | no | Uses only the local folder. Default is `false` |
| `moduleRepositoryPolicy` | no | Decides which repositories of modules are allowed. Default is `https` only |

## Virtual module

`VirtualModuleHandle.builder()`. [Guide](guides/modules/api-packages.md#share-beans)

| Option | Required | Meaning |
|---|---|---|
| `descriptor` | yes | Id and version, from `VirtualModuleDescriptor.builder()` |
| `context` | yes | The context that is shared |
| `persistent` | no | The module is never unloaded. Default is `false` |
| `disposeOnStop` | no | The context is disposed when the module stops. Default is `false` |
| `trackClassLoaderOnUnload` | no | Runs the leak check on unload. Default is `false` |

## Module states

| State | Meaning |
|---|---|
| `RESOLVED` | Found, and its dependencies are correct |
| `READY` | Its libraries are downloaded |
| `LOADED` | Its class loader is open |
| `STARTING`, `STARTED`, `START_FAILED` | Its context is being started, runs, or failed to start |
| `STOPPING`, `STOPPED`, `STOP_FAILED` | Its context is being stopped, is gone, or failed to stop |
| `UNLOADING`, `UNLOAD_FAILED` | It is being unloaded, or could not be. An unloaded module has no state, because the manager forgets it |

`RESTARTING` and `RESTART_FAILED` are deprecated and never used.

## Packages

| Package | Main classes |
|---|---|
| `me.bottdev.meshdi.api` | `Context`, `BeanRelation`, `ScopeType`, `InitializationStrategy`, `BeanLifecycleEventType`, `MeshRegistration`, `MeshUnregisterCommand` |
| `me.bottdev.meshdi.api.annotations` | `Component`, `Inject`, `Dependency`, `OnLifecycleEvent` |
| `me.bottdev.meshdi.api.exceptions` | Exceptions of contexts and beans |
| `me.bottdev.meshdi.core` | `SimpleContextBootstrap` |
| `me.bottdev.meshdi.core.builders` | `SimpleContextBuilder` |
| `me.bottdev.meshdi.core.bindings` | `FactoryBinding`, `ConstructorBinding` |
| `me.bottdev.meshdi.core.mesh` | `DagContextMesh`, `MeshContextSelectionStrategies` |
| `me.bottdev.meshdi.moduleit.api` | `ModuleManager`, `ModuleHandle`, `ModuleState`, `ModuleBatchResult`, `ModuleRepository`, `ModuleContextCustomizer` |
| `me.bottdev.meshdi.moduleit.api.annotations` | `Module`, `DependsOn`, `Library`, `Repository` |
| `me.bottdev.meshdi.moduleit.api.library` | `LibraryScope`, `RepositoryDeclaration` |
| `me.bottdev.meshdi.moduleit.core` | `SimpleModuleManager`, `SimpleModuleLoadEnvironment`, `SimpleModuleExportRegistry`, `AsyncModuleClassLoaderLeakDetector`, `VirtualModuleHandle` |
| `me.bottdev.meshdi.moduleit.core.library` | `MavenResolverLibraryLoader` |
| `me.bottdev.meshdi.moduleit.core.repository` | `LocalModuleRepository`, `CompositeModuleRepository` |
| `me.bottdev.meshdi.moduleit.core.selector` | `ModuleSelectors` |
| `me.bottdev.kern.dependency` | `DependencyLink`, `DependOrder` |
| `me.bottdev.kern.commons.key` | `KeyUtils`, with the static method `key` |
| `me.bottdev.kern.commons.diagnostic` | `Diagnostic`, `DiagnosticSink`, `DiagnosticSinkFactory` |

The `me.bottdev.kern` packages come from Kern, a library that MeshDI is built on. It is added automatically.
