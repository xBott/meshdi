# MeshDI

MeshDI is a dependency injection framework for Java. It checks dependencies at compile time, connects several contexts into a graph, and can load and unload modules while the application runs.

> MeshDI is still in development. The API can change between versions until `1.0.0`.

## Modules

| Module | What it does |
|---|---|
| `meshdi-core` | Contexts, bindings, scopes and the mesh that connects contexts |
| `meshdi-processor` | Annotation processor that finds components, checks their dependencies and generates their definitions |
| `meshdi-moduleit-core` | Loads, starts, stops and unloads modules from jars, each with its own class loader |
| `meshdi-moduleit-processor` | Annotation processor that writes the descriptor of a module into its jar |
| `meshdi-gradle-plugin` | Gradle plugin that sets up a module project |

`meshdi-api` and `meshdi-moduleit-api` contain the shared interfaces and annotations and are added automatically.

## Installation

MeshDI needs **Java 25** or newer.

```kotlin
repositories {
    mavenCentral()
    maven("https://reposlite.nimbra.net/releases")
}

dependencies {
    implementation("me.bottdev:meshdi-core:<version>")
    annotationProcessor("me.bottdev:meshdi-processor:<version>")
}
```

You can find the published versions [here](https://reposlite.nimbra.net/#/releases/me/bottdev).

An application that loads modules uses `meshdi-moduleit-core` instead of `meshdi-core`. A module needs only the API and both processors:

```kotlin
dependencies {
    compileOnly("me.bottdev:meshdi-moduleit-api:<version>")
    annotationProcessor("me.bottdev:meshdi-processor:<version>")
    annotationProcessor("me.bottdev:meshdi-moduleit-processor:<version>")
}
```

Since version `0.2.0`, the Gradle plugin `me.bottdev.meshdi.module` does this for you, and also fills in the version, the dependencies and the libraries of the module. The [guide](docs/guides/modules/gradle-plugin.md) shows how to use it.

## Examples

Imports are left out.

### Components

Mark classes with `@Component`, and MeshDI creates them and passes their dependencies to the constructor. Missing and circular dependencies are compile errors:

```java
@Component
public class Database {

    @OnLifecycleEvent(BeanLifecycleEventType.POST_CONSTRUCT)
    public void connect() {
        System.out.println("Connected");
    }

    @OnLifecycleEvent(BeanLifecycleEventType.PRE_DESTROY)
    public void disconnect() {
        System.out.println("Disconnected");
    }

    public String findUser(int id) {
        return "User " + id;
    }

}
```

```java
@Component
public class UserService {

    private final Database database;

    @Inject
    public UserService(Database database) {
        this.database = database;
    }

    public String greet(int id) {
        return "Hello, " + database.findUser(id);
    }

}
```

The context finds all generated components:

```java
Context context = SimpleContextBootstrap.bootstrap(Main.class.getClassLoader())
        .id("app")
        .build();

context.start();

String greeting = context.get(UserService.class).greet(1); // Hello, User 1

context.dispose(); // Disconnected
```

Components are lazy singletons by default. Use `@Component(init = InitializationStrategy.EAGER)` to create one when the context starts, and `scope = ScopeType.PROTOTYPE` to get a new instance each time.

### Bindings

Beans can also be registered by hand, for example to bind an interface to its implementation:

```java
Context context = new SimpleContextBuilder()
        .id("app")
        .factory(key(Storage.class), binding -> binding
                .factory(_ -> new FileStorage("data")))
        .construct(key(ReportJob.class), binding -> binding
                .implementation(ReportJob.class)
                .prototype())
        .build();

context.start();

ReportJob job = context.get(ReportJob.class); // a new job each time, with the same Storage
```

`get` throws an exception if there is no such bean. `context.resolver().find(key)` returns an `Optional` instead. Binding the same key twice is an error, unless you use `override`.

### Mesh

A mesh connects contexts. Each context gets beans only from its own bindings and from the contexts that it sees, directly or through other contexts:

```java
DagContextMesh mesh = new DagContextMesh();

Context core = new SimpleContextBuilder()
        .id("core")
        .constant(key(String.class, "app-name"), "Shop")
        .build();

Context orders = new SimpleContextBuilder()
        .id("orders")
        .build();

mesh.register(MeshRegistration.builder(core).build());
Context visible = mesh.register(MeshRegistration.builder(orders).sees("core").build());

String name = visible.get(key(String.class, "app-name")); // Shop
```

The context's own beans come first. If several visible contexts have the same bean, the lookup fails and does not pick one silently.

### Modules

A module is a jar with a class marked `@Module`. This one exports its package, so other modules can use it:

```java
@Component
@Module(id = "greeter", version = "1.2.0", exports = "com.example.greeter")
public class Greeter {

    public String greet(String name) {
        return "Hello, " + name;
    }

}
```

Another module depends on it and gets its bean:

```java
@Component(init = InitializationStrategy.EAGER)
@Module(
        id = "welcome",
        version = "1.0.0",
        dependencies = @DependsOn(id = "greeter", version = ">=1.0.0 <2.0.0")
)
public class Welcome {

    private final Greeter greeter;

    @Inject
    public Welcome(@Dependency(relation = BeanRelation.EXTERNAL) Greeter greeter) {
        this.greeter = greeter;
    }

    @OnLifecycleEvent(BeanLifecycleEventType.POST_CONSTRUCT)
    public void onStart() {
        System.out.println(greeter.greet("module"));
    }

}
```

A bean from another module is marked `EXTERNAL`, because the compiler does not see it in this module. It is checked when the module starts. `BeanRelation` is available since version `0.2.0`. In `0.1.0`, use `@Dependency(link = DependencyLink.OPTIONAL)`.

The application loads both jars from the `modules` folder:

```java
DiagnosticSinkFactory diagnostics = new DiagnosticSinkFactory() {
    @Override
    public <D extends Diagnostic> DiagnosticSink<D> create() {
        return DiagnosticSink.forwarding(System.out::println);
    }
};

ModuleLoadEnvironment environment = SimpleModuleLoadEnvironment.builder()
        .apiVersion(Semver.parse("1.0.0"))
        .apiLoader(Main.class.getClassLoader())
        .apiPackages(Set.of("me.bottdev.meshdi", "me.bottdev.kern"))
        .exportRegistry(new SimpleModuleExportRegistry())
        .diagnosticSinkFactory(diagnostics)
        .build();

try (var libraries = MavenResolverLibraryLoader.builder()
        .localRepository(Path.of("libraries"))
        .repository(new RepositoryDeclaration("maven-central", "https://repo.maven.apache.org/maven2/"))
        .build()) {

    ModuleManager manager = SimpleModuleManager.builder()
            .environment(environment)
            .libraryLoader(libraries)
            .contextMesh(new DagContextMesh())
            .dependencyResolver(new GraphStatefulVersionedDependencyResolver(new KahnSorter(new SimpleCycleDetector())))
            .leakDetector(new AsyncModuleClassLoaderLeakDetector())
            .build();

    manager.resolve(new LocalModuleRepository(Path.of("modules")));
    manager.prepareAll().join();
    manager.loadAll();
    manager.startAll(); // Hello, module

    manager.stopAll();
    manager.unloadAll().join();

}
```

Problems are reported as diagnostics, and a module that fails to start is rolled back. A module can also download libraries with `@Library` and `@Repository`. Its repositories must use `https`.

> Modules run with the full rights of the application. Load only modules that you trust.

There is a complete application with two modules in `meshdi-example`. It is a build of its own, and its modules use the Gradle plugin from this repository:

```bash
./gradlew -p meshdi-example runExample
```

## Building

```bash
./gradlew build
```

To run only the tests, use `testAll`, `testUnit` or `testIntegration`. To see the other tasks:

```bash
./gradlew tasks --group meshdi
```

## License

Copyright 2026 xBott. Licensed under the [Apache License 2.0](LICENSE).
