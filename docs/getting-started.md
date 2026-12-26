---
title: Getting started
sidebar_position: 2
description: Install MeshDI from Reposilite, set up the annotation processor and run a first example.
---

# Getting started

In this guide you create a small application with two components. You need **Java 25** or newer and Gradle.

## Install

MeshDI is published to its own Maven repository. Its other dependencies come from Maven Central.

```kotlin title="build.gradle.kts"
plugins {
    application
}

repositories {
    mavenCentral()
    maven("https://reposlite.nimbra.net/releases")
}

dependencies {
    implementation("me.bottdev:meshdi-core:0.1.0")
    annotationProcessor("me.bottdev:meshdi-processor:0.1.0")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

application {
    mainClass = "com.example.Main"
}
```

You can see all published versions in the [repository](https://reposlite.nimbra.net/#/releases/me/bottdev).

The `annotationProcessor` line is important. Without it the project compiles, but no component is found when the application runs.

## Write two components

A component is a class with `@Component`. MeshDI creates it and passes its dependencies to the constructor.

```java title="src/main/java/com/example/Database.java"
package com.example;

import me.bottdev.meshdi.api.BeanLifecycleEventType;
import me.bottdev.meshdi.api.annotations.Component;
import me.bottdev.meshdi.api.annotations.OnLifecycleEvent;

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

```java title="src/main/java/com/example/UserService.java"
package com.example;

import me.bottdev.meshdi.api.annotations.Component;
import me.bottdev.meshdi.api.annotations.Inject;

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

## Start a context

A context holds the beans. `SimpleContextBootstrap` creates one from all components that the processor found.

```java title="src/main/java/com/example/Main.java"
package com.example;

import me.bottdev.meshdi.api.Context;
import me.bottdev.meshdi.core.SimpleContextBootstrap;

public class Main {

    public static void main(String[] args) throws Exception {
        Context context = SimpleContextBootstrap.bootstrap(Main.class.getClassLoader())
                .id("app")
                .build();

        context.start();

        UserService users = context.get(UserService.class);
        System.out.println(users.greet(1));

        context.dispose();
    }

}
```

Run it with `./gradlew run`:

```text
Connected
Hello, User 1
Disconnected
```

`Database` was created when `UserService` needed it, and it was closed when the context was disposed.

## See a compile error

Remove `@Component` from `Database` and build again. The build fails, because `UserService` needs a bean that does not exist:

```text
error: Diagnostics contain 1 error(s):
    1) Missing dependency: 'com.example.UserService' requires 'com.example.Database', which does not exist
```

## Next steps

- [Components and scopes](guides/components.md) explains qualifiers, optional dependencies and lifecycles.
- [Manual bindings](guides/bindings.md) shows how to register beans without `@Component`.
- [Modules](guides/modules/index.md) shows how to load jars while the application runs.
