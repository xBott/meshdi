---
title: Gradle plugin
sidebar_position: 1.5
description: Let Gradle set up a module and fill in its version, its dependencies and its libraries.
---

# Gradle plugin

:::note

Available since version `0.2.0`.

:::

The plugin `me.bottdev.meshdi.module` does the repeated work of a module project:

- It adds the API and both annotation processors.
- It gives the version of the Gradle project to the module.
- It declares the dependencies between modules, and the version of the application that the module needs.
- It declares the libraries of the module, and the repositories that they come from.

You can still [set up a module without it](index.md#build-script).

## Apply the plugin

Tell Gradle where to find the plugin and MeshDI:

```kotlin title="settings.gradle.kts"
pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://reposlite.nimbra.net/releases")
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://reposlite.nimbra.net/releases")
    }
}

rootProject.name = "my-modules"
include("greeter", "welcome")
```

Then a module needs only this:

```kotlin title="greeter/build.gradle.kts"
plugins {
    id("me.bottdev.meshdi.module") version "0.2.0"
}

version = "1.2.0"
```

The plugin applies `java-library` and compiles with Java 25, unless you set another toolchain. It does not add repositories.

## Version of the module

Leave `version` out of `@Module`, and the module gets the version of the Gradle project:

```java
@Component
@Module(id = "greeter", exports = "com.example.greeter")
public class Greeter {
}
```

To use another version than the one of the project, set `moduleVersion` in the `meshdi` block. If `@Module` has a version, that one is used. Without any version, the module does not compile.

## Describe the module in the build script

Since version `0.3.0`, every value of `@Module` can be in the build script instead:

```kotlin title="greeter/build.gradle.kts"
version = "1.2.0"

meshdi {
    id = "greeter"
    exports("com.example.greeter")
}
```

```java
@Component
@Module
public class Greeter {
}
```

`@Module` itself is always needed. You can choose for every value where you write it:

| `@Module` | Build script | If both are set |
|---|---|---|
| `id` | `id` in `meshdi` | Must be the same, another id is an error |
| `version` | Version of the project, or `moduleVersion` in `meshdi` | `@Module` wins |
| `apiVersion` | [`apiVersion`](#version-of-the-application) in `meshdi` | `@Module` wins |
| `exports` | `exports(...)` in `meshdi` | Both are used |
| `dependencies` | [`moduleDependency`](#use-another-module), or `dependsOn` in `meshdi` | Both are used. For the same id, `@DependsOn` wins |
| `libraries` | [`sharedLibrary`, `isolatedLibrary`](#libraries) | Both are used. The same library with another version or scope is an error |
| `repositories` | [`repositories`](#repositories), or `repository` in `meshdi` | Both are used. The same id with another address is an error |

Use one of the two ways for the whole module, so that everything is in one place. Choose the id yourself and keep it, because other modules use it to find this one.

## Use another module

Add the other module as a `moduleDependency`:

```kotlin title="welcome/build.gradle.kts"
plugins {
    id("me.bottdev.meshdi.module") version "0.2.0"
}

version = "1.0.0"

dependencies {
    moduleDependency(project(":greeter"))
    moduleDependency("com.example:clock:0.3.0") // a published module
}
```

This replaces both `compileOnly` and `@DependsOn`:

- You can use the classes of the module in your code and in your tests.
- The module becomes a required dependency, and starts before yours. Its id is read from its jar.
- Every version that is compatible with the one you compile against is accepted. With `greeter` `1.2.0` this is `^1.2.0`, which means `>=1.2.0 <2.0.0`. With `clock` `0.3.0` it is `>=0.3.0 <0.4.0`.

Beans of the other module are still marked as [`EXTERNAL`](../components.md#where-a-dependency-comes-from).

:::note

If you compile against a snapshot, such as `1.0.0-SNAPSHOT`, a snapshot of a later version, such as `1.1.0-SNAPSHOT`, is not accepted. Set the range yourself, as below.

:::

### Change the version range or make it optional

Add `dependsOn` with the same id to the `meshdi` block. It replaces everything that the plugin would write for this module:

```kotlin title="welcome/build.gradle.kts"
import me.bottdev.meshdi.gradle.DependencyLink

meshdi {
    dependsOn("greeter", ">=1.0.0 <3.0.0", DependencyLink.OPTIONAL)
}
```

`dependsOn` is available since version `0.3.0`. A `@DependsOn` with the same id does the same, and it wins over the build script.

### Use a module without a jar

A [virtual module of the host](api-packages.md#share-beans) has no jar, so it cannot be a `moduleDependency`. Name it with `dependsOn`, and add the classes that you use from it as `compileOnly`:

```kotlin title="welcome/build.gradle.kts"
meshdi {
    dependsOn("host")              // any version
    dependsOn("clock", "^1.0.0")   // a range
}
```

`dependsOn` has the same options as `@DependsOn`: the id, the version range, the link and the order. Import `DependencyLink` and `DependOrder` from `me.bottdev.meshdi.gradle`.

## Version of the application

`apiVersion` is the [range of application versions](index.md#require-a-version-of-the-application) that the module works with. You can set it in the build script since version `0.3.0`:

```kotlin title="welcome/build.gradle.kts"
version = "1.0.0"

meshdi {
    apiVersion = ">=1.0.0 <2.0.0"
}
```

If `@Module` has an `apiVersion`, that one is used.

### Modules with the version of the application

If your modules are always released together with the application, use the version of the project. The class then needs no constants:

```kotlin title="welcome/build.gradle.kts"
meshdi {
    apiVersion = "=${project.version}"
    dependsOn("host", project.version)
}
```

:::warning

Write `project.version`, not `version`. Inside the `meshdi` block, `version` is the [version of MeshDI](#version-of-meshdi). The build fails if you mix them up here.

:::

Set the version of the project before the `meshdi` block, or in the root build script.

## Libraries

Add the [libraries](libraries.md) that the application downloads for the module:

```kotlin title="tool/build.gradle.kts"
dependencies {
    sharedLibrary("com.google.code.gson:gson:2.11.0")
    isolatedLibrary("org.apache.commons:commons-lang3:3.17.0")
}
```

This replaces both `compileOnly` and `@Library`. [Shared or isolated](libraries.md#shared-or-isolated) explains the difference.

Both are short forms of `library`, which takes the scope as an argument. Without a scope the library is shared:

```kotlin title="tool/build.gradle.kts"
import me.bottdev.meshdi.gradle.LibraryScope

dependencies {
    library("com.google.code.gson:gson:2.11.0")
    library("org.apache.commons:commons-lang3:3.17.0", LibraryScope.ISOLATED)
}
```

Import `LibraryScope` from `me.bottdev.meshdi.gradle`. The one in `me.bottdev.meshdi.moduleit.api.library` is only for `@Library`.

Version catalogs, platforms and versions such as `2.+` work too. The module gets the exact version that it is compiled with.

:::note

When the application runs, Maven rules choose the versions of the dependencies of a library, and your platform is not used for them. They can differ from the versions in your Gradle build. If one of them must have a certain version, add it as a library too.

:::

These cannot be a library: projects, files, and dependencies with `exclude` or `isTransitive = false`.

### Repositories

Shared libraries always come from the repositories of the application. For isolated libraries, the module also brings the Maven repositories of its build script:

```kotlin title="tool/build.gradle.kts"
repositories {
    mavenCentral()
    maven("https://repo.example.com/releases") { name = "company" }
}
```

- Only `https` addresses are used, so `mavenLocal()` is left out.
- User names and passwords are never written into the jar. If a repository needs them, add it to the application.
- The plugin cannot see the repositories of `settings.gradle.kts`. Name them here:

```kotlin title="tool/build.gradle.kts"
meshdi {
    repository("company", "https://repo.example.com/releases")
}
```

## Version of MeshDI

The plugin adds MeshDI in its own version. To use another one:

```kotlin
meshdi {
    version = "0.2.1"
}
```

It must be `0.2.0` or newer, because older annotation processors do not read the values of the plugin. `id`, `apiVersion`, `exports`, and the link and the order of `dependsOn`, need `0.3.0`.

## Errors

| Message | What to do |
|---|---|
| `The module has no id` | Set `id` in the `meshdi` block, or in `@Module` |
| `The module has the id ... in @Module, but ... in the build` | Remove one of the two ids |
| `Module "..." has no version` | Set `version` in the build script, or in `@Module` |
| `Module dependency ... is not a MeshDI module` | The jar has no `META-INF/meshdi-module`. Use `compileOnly` for normal libraries |
| `... have the same module id` | Two dependencies are the same module. Remove one |
| `... depends on a module with the same id` | Change the `id` of one of the two modules |
| `... version range has incorrect format` | Use a range such as `^1.0.0`. In the `meshdi` block, use `project.version` for the version of the project |
| `The version of module ... must be a text` | Use `project.version` instead of `version` |
| `... more than one dependsOn for the module` | Keep one of them |
| `... need MeshDI 0.3.0 or newer` | Remove `version` from the `meshdi` block, or set a newer one |
| `Library ... is both shared and isolated` | Keep one of the two lines |
| `Library ... is different in the build` | `@Library` and the build script have another version or scope. Remove the `@Library` |
| `Library ... uses exclude, isTransitive = false ...` | Remove it. The application always downloads a library with its dependencies |
| `... cannot be a library` | Use `moduleDependency` for a module, and `implementation` for code that you put into the jar yourself |
