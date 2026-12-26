---
title: Leak diagnostics
sidebar_position: 6
description: Check that an unloaded module is really removed from memory, and find what holds it.
---

# Leak diagnostics

After a module is unloaded, Java can free its classes only when nothing uses them any more. One forgotten reference to any object of the module keeps the whole module in memory. MeshDI checks this for you after every unload.

## What is reported

| Diagnostic | Severity | Meaning |
|---|---|---|
| `module_unload_freed` | INFO | The module is gone from memory |
| `module_unload_leaked` | ERROR | The module was still in memory when the time ran out |
| `module_unload_context_class_loader_released` | WARN | Threads that the module started are still running. Their names are in the message |
| `module_unload_leak_check_disabled` | INFO | The module was not checked, for example because it is a virtual module |

A leak does not make the unload fail. The module is unloaded, and only its memory is not free. It can also be freed later, so `leaked` means "not freed in time".

`unload` and `unloadAll` return a future that completes after the check. A leak is reported in the diagnostics only, not in the result.

## Common causes

**A thread that still runs.** Stop everything that you start:

```java
@Component(init = InitializationStrategy.EAGER)
public class Poller {

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();

    @OnLifecycleEvent(BeanLifecycleEventType.PRE_DESTROY)
    public void stop() {
        executor.shutdownNow();
    }

}
```

**A listener that is still registered** in the host or in another module. Remove it in `PRE_DESTROY`.

**An object that the host keeps,** such as a bean, a context, a `ModuleHandle`, or an exception that was thrown by the module. Do not keep them in fields or in collections that live longer than the module.

**A static field or a `ThreadLocal` in a shared library** that holds an object of the module, such as a cache of classes. Clear it in `PRE_DESTROY`, or make the library `ISOLATED`.

## Threads and the context class loader

Every Java thread has a context class loader, and a new thread takes it from the thread that creates it. While MeshDI starts or stops a module, it sets this to the class loader of the module, so that libraries can find the module's classes.

As a result, a thread that a library creates at that moment also holds the module, even if the library is shared and its thread never uses the module. HTTP clients are a typical example. OkHttp, for one, keeps background threads for connections.

MeshDI solves this on unload. It finds the threads that still have the class loader of the module, sets another one, and reports `module_unload_context_class_loader_released`. The module can then be freed. Two cases remain yours:

- A thread that **runs code of the module** still holds it. You see the warning first and then `leaked`. The warning contains the name of the thread.
- **Virtual threads** are not checked. Stop them yourself.

Treat the warning as a reminder to close something. For OkHttp:

```java
@OnLifecycleEvent(BeanLifecycleEventType.PRE_DESTROY)
public void onStop() {
    client.dispatcher().executorService().shutdown();
    client.connectionPool().evictAll();
}
```

## Find the leak

1. Look for `module_unload_context_class_loader_released` before the leak. It gives you the names of the threads.
2. If there is none, take a heap dump of the running application:

   ```bash
   jcmd <pid> GC.heap_dump leak.hprof
   ```

3. Open it in a tool such as Eclipse MAT or VisualVM and search for `ModuleClassLoader`. Pick the instance whose `moduleId` is your module, and show the path to its GC roots without weak and phantom references. The path ends at the object that holds the module.

## Change the check

The manager waits 10 seconds. To wait longer:

```java
ModuleManager manager = SimpleModuleManager.builder()
        .environment(environment)
        .libraryLoader(libraries)
        .contextMesh(new DagContextMesh())
        .dependencyResolver(new GraphStatefulVersionedDependencyResolver<>(
                new KahnSorter(new SimpleCycleDetector())))
        .leakDetector(new AsyncModuleClassLoaderLeakDetector())
        .leakCheckTimeout(Duration.ofSeconds(30))
        .build();
```

The detector calls `System.gc()` a few times in the background, because the JVM may otherwise not free the classes for a long time. If this is a problem for your application, use `new AsyncModuleClassLoaderLeakDetector(List.of())`. It then only waits, and can report a module as leaked just because the JVM has not cleaned up yet. The same happens if the JVM runs with `-XX:+DisableExplicitGC`.
