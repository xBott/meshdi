---
title: Stopping and unloading
sidebar_position: 3
description: Stop, restart, unload and replace modules while the application runs.
---

# Stopping and unloading

- **Stop** destroys the beans of a module. The module stays loaded and can be started again.
- **Unload** also closes its class loader, so the memory can be freed and the jar can be replaced. A module must be stopped first.

`stopAll()` and `unloadAll()` handle dependent modules before the modules that they depend on.

## One module

When you stop one module, the modules that depend on it are affected too. A selector decides what to do with them:

| Selector | What it does |
|---|---|
| `ModuleSelectors.CASCADE` | Includes all modules that depend on this one, directly or through others |
| `ModuleSelectors.IF_UNUSED` | Refuses with an exception if another module depends on this one |

```java
ModuleBatchCommand<ModuleBatchResult<ModuleHandle>> stop = manager.stop("greeter", ModuleSelectors.CASCADE);

stop.handles().forEach(handle -> System.out.println(handle.descriptor().id())); // welcome, greeter
stop.confirm();
```

Nothing happens until you call `confirm()`, so you can show the list to a user first.

Unloading works in the same way, but the result is a future. It completes when the [leak check](leaks.md) is done:

```java
manager.unload("greeter", ModuleSelectors.CASCADE).confirm().join();
```

`restart` stops the selected modules and starts them again, with the same jars. Modules that were not running are started as well.

## Replace a module

To load a new version of a jar, unload the module, replace the file and run all steps again:

```java
manager.stop("welcome", ModuleSelectors.IF_UNUSED).confirm();
manager.unload("welcome", ModuleSelectors.IF_UNUSED).confirm().join();

Files.move(Path.of("updates/welcome.jar"), Path.of("modules/welcome.jar"), StandardCopyOption.REPLACE_EXISTING);

manager.resolve(new LocalModuleRepository(Path.of("modules")));
manager.prepareAll().join();
manager.loadAll();
manager.startAll();
```

Modules that are already running are skipped. The diagnostics report them as warnings, and `startAll` even as errors, such as `Module must be just loaded or stopped: greeter. Actual state: STARTED`. You can ignore these lines.

:::note

`startAll` starts every module that is not running, including modules that you stopped earlier.

:::

If other modules depend on the one that you replace, use `CASCADE` for both calls. The dependent modules are then unloaded too, and `resolve` finds them again.

## Prepare, load or start one module

`prepare`, `load` and `start` also take a selector, which selects the modules that this one **depends on**.

:::warning Known problem in 0.1.0 and 0.2.0

For these three methods, `CASCADE` selects the direct dependencies of the module and everything that depends on those. It misses dependencies of dependencies. If `c` needs `b` and `b` needs `a`, then `start("c", CASCADE)` does not start `a`, and `b` and `c` fail to start.

Use `prepareAll`, `loadAll` and `startAll` instead, or start the modules one after another with your own selector:

```java
manager.start("a", (id, modules) -> List.of(modules.getHandle(id))).confirm();
```

`stop`, `unload` and `restart` are not affected.

:::

## When something fails

| State | What happened | What you can do |
|---|---|---|
| `START_FAILED` | The module threw an error while it started. The start was rolled back | Start it again or unload it |
| `STOP_FAILED` | The module could not be stopped cleanly | Stop it again |
| `UNLOAD_FAILED` | Another module still depends on it | Unload that module first, then try again |
