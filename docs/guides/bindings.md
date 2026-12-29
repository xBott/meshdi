---
title: Manual bindings
sidebar_position: 2
description: Register beans in code, for constants, interfaces and classes that you cannot annotate.
---

# Manual bindings

Not every bean can be a component. You register constants, interfaces and classes from libraries by hand, with a `SimpleContextBuilder`.

The examples use this static import:

```java
import static me.bottdev.kern.commons.key.KeyUtils.key;
```

## Constants, factories and constructors

```java
Context context = new SimpleContextBuilder()
        .id("app")
        // a value that already exists
        .constant(key(String.class, "data-dir"), "data")
        // your code creates the bean
        .factory(key(Storage.class), binding -> binding
                .dependsOn(key(String.class, "data-dir"))
                .factory(resolver -> new FileStorage(resolver.get(key(String.class, "data-dir")))))
        // MeshDI calls the constructor
        .construct(key(ReportJob.class), binding -> binding
                .implementation(ReportJob.class)
                .prototype())
        .build();

context.start();

ReportJob job = context.get(ReportJob.class);
```

`construct` follows the same rules as a component: one constructor, or exactly one with `@Inject`. When the key and the class are the same and you need no options, `construct(ReportJob.class)` is enough.

Unlike components, these beans are checked when `build()` runs, not when you compile. `build()` throws a `ContextBuildException` if a required dependency is missing or circular.

## Declare what a factory needs

MeshDI cannot see inside a factory. `dependsOn` tells it which beans the factory requests, so that it can check them and create eager beans in the right order. Without it, a missing bean is found only when the factory runs.

If the bean can be missing or comes from another context, add its [relation](components.md#where-a-dependency-comes-from), such as `dependsOn(key(Greeter.class), BeanRelation.EXTERNAL)`.

A factory must not return `null`.

## Options

Both kinds of binding have the same options as `@Component`:

```java
Context context = new SimpleContextBuilder()
        .id("app")
        .factory(key(ConnectionPool.class), binding -> binding
                .eager()
                .singleton()
                .eventHandler(BeanLifecycleEventType.PRE_DESTROY, ConnectionPool::close)
                .factory(_ -> new ConnectionPool()))
        .build();
```

A binding has one handler for each event type. A second handler for the same type replaces the first.

## Combine with components

`SimpleContextBootstrap` returns a builder that already contains the components, so you can add bindings to it. This is how you register a component under an interface:

```java
Context context = SimpleContextBootstrap.bootstrap(Main.class.getClassLoader())
        .id("app")
        .factory(key(Storage.class), binding -> binding
                .dependsOn(key(FileStorage.class))
                .factory(resolver -> resolver.get(key(FileStorage.class))))
        .build();
```

`Storage` and `FileStorage` are then the same object.

A component that needs `Storage` must mark it as `PROVIDED`, because the processor does not see manual bindings:

```java
@Component
public class DocumentService {

    private final Storage storage;

    public DocumentService(@Dependency(relation = BeanRelation.PROVIDED) Storage storage) {
        this.storage = storage;
    }

}
```

If somebody removes the binding, `build()` fails and names the missing bean. `PROVIDED` is available since version `0.2.0`.

## Replace a binding

Binding the same key twice throws a `DuplicateBindingException`. Use `override` to replace a binding on purpose, for example in a test:

```java
Context context = SimpleContextBootstrap.bootstrap(Main.class.getClassLoader())
        .id("test")
        .override(FactoryBinding.builder(key(MailClient.class))
                .factory(_ -> new FakeMailClient()))
        .build();
```

`merge` adds all bindings of another builder. It also throws if both have the same key.

## Create an object without registering it

`autowire` calls the constructor of a class and passes beans to it. The context does not keep the object, so you must close it yourself:

```java
ReportJob job = context.autowire(ReportJob.class);
```
