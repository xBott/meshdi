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
- It declares the dependencies between modules.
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

If `@Module` has a version, that one is used. Without any version, the module does not compile.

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

Add a `@DependsOn` with the same id. It replaces everything that the plugin would write for this module:

```java
@Module(
        id = "welcome",
        dependencies = @DependsOn(id = "greeter", version = ">=1.0.0 <3.0.0", link = DependencyLink.OPTIONAL)
)
```

Use `@DependsOn` and `compileOnly` also for a [virtual module of the host](api-packages.md#share-beans), because it has no jar.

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

It must be `0.2.0` or newer, because older annotation processors do not read the values of the plugin.

## Errors

| Message | What to do |
|---|---|
| `Module "..." has no version` | Set `version` in the build script, or in `@Module` |
| `Module dependency ... is not a MeshDI module` | The jar has no `META-INF/meshdi-module`. Use `compileOnly` for normal libraries |
| `... have the same module id` | Two dependencies are the same module. Remove one |
| `... depends on a module with the same id` | Change the `id` of one of the two modules |
| `Library ... is both shared and isolated` | Keep one of the two lines |
| `Library ... is different in the build` | `@Library` and the build script have another version or scope. Remove the `@Library` |
| `Library ... uses exclude, isTransitive = false ...` | Remove it. The application always downloads a library with its dependencies |
| `... cannot be a library` | Use `moduleDependency` for a module, and `implementation` for code that you put into the jar yourself |
