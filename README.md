# MeshDI

MeshDI is a Java dependency injection framework. It provides a lightweight API for registering bindings, resolving beans, managing bean lifecycle, and composing multiple contexts into a mesh.

## Modules

- `meshdi-api` - public API, annotations, scopes, lifecycle contracts, and exceptions.
- `meshdi-core` - default container implementation, binding container, bean resolver, scopes, and context mesh logic.
- `meshdi-processor` - annotation processor support for MeshDI metadata.
- `meshdi-moduleit` - module layer for meshdi.
- `meshdi-example` - example usage of meshdi framework with modules.

## Features

- Constructor and factory bindings
- Singleton and prototype scopes
- Lazy and eager initialization strategies
- `@Inject`, `@Dependency`, `@Component`, and `@OnLifecycleEvent` annotations
- Context graph / mesh support
- Compile-time dependency analysis
- Dynamic Module loading / unloading
- Semantic Version resolution

## Requirements

- JDK 25 or newer
- Gradle (the wrapper scripts are in the repository, the wrapper jar is not committed)

## Build and test

Common tasks (list them with `./gradlew tasks --group meshdi`):

| Task | What it does |
|---|---|
| `./gradlew quickCheck` | Compiles everything, examples included, and runs the unit tests. No Javadoc, no jars. The fast loop while coding. |
| `./gradlew testUnit` | Unit tests of every library: every test class except `*IntegrationTest`. |
| `./gradlew testIntegration` | Integration tests only: real module jars and fake Maven repositories. |
| `./gradlew testAll` | Every library test. |
| `./gradlew testCore` | Tests of `meshdi-api`, `meshdi-core` and `meshdi-processor`. |
| `./gradlew testModuleit` | Tests of the `meshdi-moduleit` projects. |
| `./gradlew fastBuild` | Library jars plus all tests, without sources and Javadoc jars. |
| `./gradlew buildLibs` | Full build of the library projects (jars, sources, Javadoc, tests). Skips the examples. |
| `./gradlew build` | Full build of everything, examples included. |
| `./gradlew publishLibsLocal` | Publishes the libraries to the local Maven repository (`~/.m2`). |

Every `test*` group task writes one merged HTML report to `build/reports/tests/<task>/index.html`, also when a test fails.

Options for any test task:

- `-Ptest.verbose` logs every test and its output, not only failures and skipped tests.
- `-Ptest.failFast` stops a test task at the first failure.
- A single project and class work as usual: `./gradlew :meshdi-core:test --tests '*SingletonScopeTest'`.

Each project also has its own `unitTest` and `integrationTest` tasks, so `./gradlew :meshdi-core:unitTest` runs one project.

The projects compile with a JDK 25 toolchain whatever JDK runs Gradle. The `.env` file with publishing credentials is only needed to publish.

## Basic Usage

```java
import me.bottdev.kern.commons.key.SimpleTypedKey;
import me.bottdev.meshdi.core.builders.SimpleContextBuilder;

var serviceKey = SimpleTypedKey.of(MyService.class);

var context = new SimpleContextBuilder()
        .id("app")
        .construct(serviceKey, binding -> binding
                .implementation(MyService.class)
                .singleton()
                .lazy())
        .build();

context.start();

MyService service = context.getResolver().get(serviceKey);
```

## Resolution rules

- `get` throws `BeanResolvationException` when nothing is bound to the key. Use `find`, which returns an `Optional`, for beans that may be absent.
- A dependency marked `@Dependency(link = DependencyLink.OPTIONAL)` is injected as `null` when it is absent.
- Binding the same key twice in one context fails with `DuplicateBindingException`. Use `override(...)` on the builder to replace a binding on purpose.
- In a mesh, a key bound by more than one reachable context fails with `MeshAmbiguousLookupException` instead of picking one silently.
- A singleton is created once even under concurrent access and is published only after its `POST_CONSTRUCT` handlers have completed.
- `@Inject` marks a constructor and `@Dependency` marks a constructor parameter. Field injection is not supported.

## Modules

- The `@Module` annotation processor writes the module descriptor into the jar as a data file (`ModuleDescriptorCodec` format). Loading a candidate never executes code from the jar before the module is accepted. Modules built with an older processor must be rebuilt.
- Repositories declared by a module must use `https`. They are used only for that module's isolated libraries; shared libraries are always resolved against the repositories configured by the host.
- Packages exported by a module are visible only to modules that declare a dependency on it. Two modules cannot export the same package.
- A module whose start fails is rolled back (its context is removed from the mesh and disposed) and can be started again or unloaded.

## Example

```bash
./gradlew runExample        # assembles build/example-run and runs the host there
./gradlew assembleExample   # only assembles: host jar plus modules/
./gradlew cleanExample      # deletes build/example-run, including downloaded libraries
```

Pass `-Pmeshdi.example.dir=/some/path` to assemble the example somewhere else.

## Project Status

MeshDI is currently in early development.

## License

Copyright 2026 xBott. Licensed under the [Apache License 2.0](LICENSE).