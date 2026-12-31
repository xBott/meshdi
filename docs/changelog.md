---
title: Changelog
sidebar_position: 6
description: What changed in each version of MeshDI.
---

# Changelog

Versions follow [Semantic Versioning](https://semver.org). Until `1.0.0`, a minor version can contain breaking changes.

## 0.3.0 (unreleased)

### Changed

**meshdi-moduleit**
- An invalid version range in `apiVersion` or `@DependsOn`, such as `=unspecified`, is a compile error. Before, it compiled and matched no version.

### Added

**meshdi-gradle-plugin**
- Every value of `@Module` can be set in the build script. The `meshdi` block has the new options `id`, `moduleVersion`, `apiVersion`, `exports` and `dependsOn`. Both ways can be mixed.

**meshdi-moduleit**
- `id` of `@Module` can be left out if the build sets it.

## 0.2.0 (2026-12-31)

Bean relations, a context customizer for modules, and a Gradle plugin that sets up a module.

### Changed

**meshdi-api**
- **Breaking:** `relation` of `@Dependency` replaces `link`, and its type is `BeanRelation`. Change `link = DependencyLink.OPTIONAL` to `relation = BeanRelation.OPTIONAL`, or better to `EXTERNAL` or `PROVIDED` if the bean must exist. `link` of `@DependsOn` stays.
- **Breaking:** a class that is registered with `construct` or created with `autowire`, and was compiled with `link`, must be compiled again. Otherwise its optional dependencies are treated as required. Compiled `@Component` classes keep working.
- `dependsOn` with a `DependencyLink` is deprecated. Use it with a `BeanRelation`.

**meshdi-moduleit**
- **Breaking:** the constructor of `SimpleModuleManager` has a new last parameter, the `ModuleContextCustomizer`. Nothing changes if you use `SimpleModuleManager.builder()`.
- **Breaking:** `ModuleStartDiagnostic` has the new case `CustomizationFailed`. A `switch` over all cases without a `default` needs it too.
- A repository of a module that has the same address as one of the host is treated as the one of the host, even if its id is different. Before, it was reported as rejected.
- An invalid module version, such as `1.x`, is a compile error. Before, the jar was rejected when the application resolved it.

### Added

**meshdi-gradle-plugin**
- The Gradle plugin `me.bottdev.meshdi.module` sets up a module project. It adds MeshDI, uses the version of the Gradle project for the module, and turns every `moduleDependency` into a dependency between modules.
- `sharedLibrary`, `isolatedLibrary` and `library` in the build script declare the libraries of a module. Isolated libraries also bring the repositories of the build.

**meshdi-api**
- `BeanRelation` says where a dependency comes from. `EXTERNAL` is a bean of another context or module and is checked when the context starts. `PROVIDED` is a bean that is added to the context by hand and is checked when the context is built. Neither can be `null`.

**meshdi-moduleit**
- `ModuleContextCustomizer` lets the host add its own beans to the context of every module. Set it with `contextCustomizer` of `SimpleModuleManager`.
- `version` of `@Module` can be left out if the build sets it.

## 0.1.0 (2026-12-26)

The first release. The changes are compared with `0.0.16-SNAPSHOT`.

### Removed

- Field targets of `@Inject` and `@Dependency`. Use constructor injection.
- The empty artifact `meshdi-moduleit`. Use its submodules, such as `meshdi-moduleit-core`.

### Changed

**meshdi-core**
- `get` throws an exception when a bean is missing, and `find` returns an empty `Optional`.
- Binding the same key twice is an error. Use `override` to replace a binding.
- A bean that several visible contexts have is reported as ambiguous.
- Eager beans are created in the order of their dependencies.
- `PRE_DESTROY` handlers run before `dispose`, and a bean that fails to be destroyed does not stop the others.

**meshdi-moduleit**
- The module descriptor is a data file, so no code of a module runs while it is discovered. Modules built with an older version must be rebuilt.
- Repositories of a module must use `https` and are used only for its own isolated libraries.
- Exported packages are visible only to modules that depend on the exporter, and two modules cannot export the same package.
- `RESTARTING` and `RESTART_FAILED` are deprecated, because nothing uses them.

**Dependencies**
- Kern is updated to `0.1.0`.
- Users of the annotation processors no longer download `auto-service`.

### Added

- Diagnostics for beans that fail to be destroyed, rejected repositories, export conflicts and invalid descriptors.
- The Apache 2.0 license.

### Fixed

- The mesh, singletons and the module manager can be used from several threads.
- A module that fails to start is rolled back, and can be started again or unloaded.
- A missing optional module dependency does not stop a module from starting.
- One broken jar does not stop other modules from being found.
- The class loader of a module is closed on unload, and threads that still hold it are released.
