---
title: Writing a module
sidebar_label: Writing a module
sidebar_position: 1
description: Create a module, export classes from it and use another module.
---

# Writing a module

A module is a jar that an application loads while it runs. Each module has its own class loader and its own [context](../components.md#the-context). Modules use each other's beans through the [mesh](../mesh.md).

This guide creates two modules: `greeter`, and `welcome`, which uses it. The [next page](loading.md) loads them.

:::warning

A module runs with the full rights of the application. Load only modules that you trust.

:::

## Build script

:::tip

The [Gradle plugin](gradle-plugin.md) sets this up for you, and also fills in the version, the dependencies and the libraries of the module. This page shows how to do it by hand.

:::

A module needs the API and both annotation processors:

```kotlin title="greeter/build.gradle.kts"
plugins {
    java
}

repositories {
    mavenCentral()
    maven("https://reposlite.nimbra.net/releases")
}

dependencies {
    compileOnly("me.bottdev:meshdi-moduleit-api:0.1.0")
    annotationProcessor("me.bottdev:meshdi-processor:0.1.0")
    annotationProcessor("me.bottdev:meshdi-moduleit-processor:0.1.0")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}
```

The API is `compileOnly`, because the application provides it at run time. Do not pack it into the jar.

## Declare a module

One class in the project has `@Module`. It is usually also a component:

```java title="greeter/src/main/java/com/example/greeter/Greeter.java"
package com.example.greeter;

import me.bottdev.meshdi.api.annotations.Component;
import me.bottdev.meshdi.moduleit.api.annotations.Module;

@Component
@Module(id = "greeter", version = "1.2.0", exports = "com.example.greeter")
public class Greeter {

    public String greet(String name) {
        return "Hello, " + name;
    }

}
```

:::note

Import `Module` by name, as above. With only a wildcard import, Java uses `java.lang.Module` and the code does not compile.

:::

`exports` lists the packages that other modules can use. Subpackages are not included, so list each one. Two modules cannot export the same package.

Every other class of the module is hidden from other modules. The module can have as many components as you like.

## Use another module

```kotlin title="welcome/build.gradle.kts"
plugins {
    java
}

repositories {
    mavenCentral()
    maven("https://reposlite.nimbra.net/releases")
}

dependencies {
    compileOnly("me.bottdev:meshdi-moduleit-api:0.1.0")
    compileOnly(project(":greeter"))
    annotationProcessor("me.bottdev:meshdi-processor:0.1.0")
    annotationProcessor("me.bottdev:meshdi-moduleit-processor:0.1.0")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}
```

```java title="welcome/src/main/java/com/example/welcome/Welcome.java"
package com.example.welcome;

import com.example.greeter.Greeter;
import me.bottdev.meshdi.api.BeanLifecycleEventType;
import me.bottdev.meshdi.api.BeanRelation;
import me.bottdev.meshdi.api.InitializationStrategy;
import me.bottdev.meshdi.api.annotations.Component;
import me.bottdev.meshdi.api.annotations.Dependency;
import me.bottdev.meshdi.api.annotations.OnLifecycleEvent;
import me.bottdev.meshdi.moduleit.api.annotations.DependsOn;
import me.bottdev.meshdi.moduleit.api.annotations.Module;

@Component(init = InitializationStrategy.EAGER)
@Module(
        id = "welcome",
        version = "1.0.0",
        dependencies = @DependsOn(id = "greeter", version = ">=1.0.0 <2.0.0")
)
public class Welcome {

    private final Greeter greeter;

    public Welcome(@Dependency(relation = BeanRelation.EXTERNAL) Greeter greeter) {
        this.greeter = greeter;
    }

    @OnLifecycleEvent(BeanLifecycleEventType.POST_CONSTRUCT)
    public void onStart() {
        System.out.println(greeter.greet("module"));
    }

    @OnLifecycleEvent(BeanLifecycleEventType.PRE_DESTROY)
    public void onStop() {
        System.out.println("Goodbye");
    }

}
```

Three things matter here:

- **`@DependsOn` declares the dependency between modules.** It lets `welcome` see the exported classes and the beans of `greeter`, and makes `greeter` start first. The version range uses the npm syntax and is `*` by default.
- **The bean is marked `EXTERNAL`.** The compiler sees only the components of this project, so a `REQUIRED` `Greeter` would be reported as missing. An `EXTERNAL` bean is checked when the module starts. If no module that `welcome` depends on has it, `welcome` does not start, and the diagnostic names the bean. It is never `null`.
- **The component is eager.** Nothing asks for `Welcome`, so without `EAGER` it would never be created.

If the module can also work alone, use `@DependsOn(id = "greeter", link = DependencyLink.OPTIONAL)` and mark the bean as `BeanRelation.OPTIONAL`. Then `greeter` can be missing, and the code must handle `null`.

:::note

`BeanRelation` is available since version `0.2.0`. In `0.1.0`, use `@Dependency(link = DependencyLink.OPTIONAL)` for a bean of another module.

:::

## What the jar contains

The processor writes the declaration into `META-INF/meshdi-module`:

```properties
apiVersion=*
dependencies.0.id=greeter
dependencies.0.link=REQUIRED
dependencies.0.order=AFTER
dependencies.0.version=>\=1.0.0 <2.0.0
format=1
id=welcome
version=1.0.0
```

The application reads this file to find modules. No code of the module runs until the module is started.

## Require a version of the application

`apiVersion` is the range of application versions that the module works with, for example `apiVersion = ">=1.0.0 <2.0.0"`. It is compared with the version that the application [gives to its environment](loading.md#create-a-module-manager), not with the version of MeshDI.
