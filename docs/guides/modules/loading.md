---
title: Loading modules
sidebar_position: 2
description: Create a module manager, find module jars and start them.
---

# Loading modules

The application that loads modules is called the host. It uses `meshdi-moduleit-core` instead of `meshdi-core`:

```kotlin title="host/build.gradle.kts"
plugins {
    application
}

repositories {
    mavenCentral()
    maven("https://reposlite.nimbra.net/releases")
}

dependencies {
    implementation("me.bottdev:meshdi-moduleit-core:0.1.0")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

application {
    mainClass = "com.example.host.Main"
}
```

## Create a module manager

This host loads all jars from the `modules` folder, starts them, and then stops and unloads them:

```java title="host/src/main/java/com/example/host/Main.java"
package com.example.host;

import me.bottdev.kern.commons.diagnostic.Diagnostic;
import me.bottdev.kern.commons.diagnostic.DiagnosticSink;
import me.bottdev.kern.commons.diagnostic.DiagnosticSinkFactory;
import me.bottdev.kern.dependency.versioned.graph.GraphStatefulVersionedDependencyResolver;
import me.bottdev.kern.struct.algorithms.cycle.SimpleCycleDetector;
import me.bottdev.kern.struct.algorithms.sort.KahnSorter;
import me.bottdev.meshdi.core.mesh.DagContextMesh;
import me.bottdev.meshdi.moduleit.api.ModuleLibraryLoader;
import me.bottdev.meshdi.moduleit.api.ModuleLoadEnvironment;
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
import java.util.Set;

public class Main {

    public static void main(String[] args) throws Exception {
        try (MavenResolverLibraryLoader libraries = MavenResolverLibraryLoader.builder()
                .localRepository(Path.of("libraries"))
                .repository(new RepositoryDeclaration("maven-central", "https://repo.maven.apache.org/maven2/"))
                .build()) {

            ModuleManager manager = createManager(libraries);

            manager.resolve(new LocalModuleRepository(Path.of("modules")));
            manager.prepareAll().join();
            manager.loadAll();
            manager.startAll();

            manager.stopAll();
            manager.unloadAll().join();
        }
    }

    private static ModuleManager createManager(ModuleLibraryLoader libraries) {
        DiagnosticSinkFactory diagnostics = new DiagnosticSinkFactory() {
            @Override
            public <D extends Diagnostic> DiagnosticSink<D> create() {
                return DiagnosticSink.forwarding(d -> System.out.println(d.severity() + " " + d.message()));
            }
        };

        ModuleLoadEnvironment environment = SimpleModuleLoadEnvironment.builder()
                .apiVersion(Semver.parse("1.0.0"))
                .apiLoader(Main.class.getClassLoader())
                .apiPackages(Set.of("me.bottdev.meshdi", "me.bottdev.kern"))
                .exportRegistry(new SimpleModuleExportRegistry())
                .diagnosticSinkFactory(diagnostics)
                .build();

        return SimpleModuleManager.builder()
                .environment(environment)
                .libraryLoader(libraries)
                .contextMesh(new DagContextMesh())
                .dependencyResolver(new GraphStatefulVersionedDependencyResolver<>(
                        new KahnSorter(new SimpleCycleDetector())))
                .leakDetector(new AsyncModuleClassLoaderLeakDetector())
                .build();
    }

}
```

- `apiVersion` is the version of your application. Modules can [require a range of it](index.md#require-a-version-of-the-application).
- `apiPackages` are the packages of the host that modules can use. Keep `me.bottdev.meshdi` and `me.bottdev.kern`, because modules cannot start without them. See [API packages](api-packages.md) for your own.
- `diagnosticSinkFactory` receives everything that happens to modules.

The other options are in the [reference](../../reference.md#module-manager).

## Run it

Copy the jars of `greeter` and `welcome` from the [previous page](index.md) into `modules`, in the folder where the host runs. The host prints one line for every step. These are the lines about starting and stopping:

```text
INFO Successfully started module: greeter 1.2.0
Hello, module
INFO Successfully started module: welcome 1.0.0
INFO Successfully started modules: 2x
Goodbye
INFO Successfully stopped module: welcome 1.0.0
INFO Successfully stopped module: greeter 1.2.0
INFO Successfully stopped modules: 2x
```

## The steps

| Step | Method | What happens | State after it |
|---|---|---|---|
| 1 | `resolve` | Reads the descriptors, checks versions and sorts modules by their dependencies | `RESOLVED` |
| 2 | `prepareAll` | Downloads [libraries](libraries.md) in the background | `READY` |
| 3 | `loadAll` | Creates the class loaders and registers the exported packages | `LOADED` |
| 4 | `startAll` | Creates the context of each module and its eager beans | `STARTED` |

Each step only takes modules that are ready for it, and reports the others as a warning or an error. It is safe to run all steps again after you add a new jar.

Modules start after the modules that they depend on. A module that fails to start is rolled back and gets the state `START_FAILED`. Other modules still start, unless they depend on it. You can start it again or unload it.

:::warning One broken dependency stops the whole group

`resolve` checks all new modules together. If one of them needs a module that is missing or has the wrong version, **none** of the new modules is resolved. The diagnostic says which one is the problem. A jar with a broken descriptor or the wrong `apiVersion` is only skipped.

:::

## Handle problems

The manager does not throw when a module fails. It reports a diagnostic, and the result says which modules were affected:

```java
ModuleBatchResult<ModuleHandle> result = manager.startAll();

for (ModuleHandle failed : result.failed()) {
    System.err.println("Did not start: " + failed.descriptor().id() + " (" + failed.state() + ")");
}
```

:::note

`isSuccess()` is also `true` when only some modules failed. Check `failed()` if every module matters.

:::

A diagnostic has a `severity()`, a `type()` for code, such as `module_start_context_start_failed`, and a `message()` for people. Many also have a `cause()`. Print the whole diagnostic while you develop, because the message does not contain the deeper causes.

## Work with a running module

```java
ModuleHandle handle = manager.getHandle("greeter"); // null if there is no such module

if (handle != null && handle.state() == ModuleState.STARTED) {
    Context context = handle.context();
    System.out.println(context.bindingManager().size() + " beans");
}
```

:::warning

Do not keep a handle, a context or a bean of a module in a field. It stops the module from being [removed from memory](leaks.md).

:::

You can call the manager from any thread. Only one operation runs at a time, so code that runs when a module starts must not wait for another thread that uses the manager.
