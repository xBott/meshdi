---
title: Components and scopes
sidebar_position: 1
description: Declare components, inject dependencies, choose a scope and react to lifecycle events.
---

# Components and scopes

A component is a class that MeshDI creates for you. The [annotation processor](annotation-processor.md) finds it when you compile, so nothing is scanned when the application starts.

The short examples on this page leave out imports. The [reference](../reference.md#packages) lists the packages.

## Declare a component

```java
@Component
public class ReportService {

    private final Database database;

    @Inject
    public ReportService(Database database) {
        this.database = database;
    }

}
```

Dependencies are passed only through the constructor. Field injection is not supported.

- With one constructor, `@Inject` is optional.
- With several constructors, exactly one must have `@Inject`.

The class must be a top-level class that is not abstract. Its constructor cannot be private, cannot throw checked exceptions and cannot have primitive parameters. Records and interfaces cannot be components.

## Keys and qualifiers

Every bean has a key, which is a class and an optional text called a qualifier. A component is registered under **its own class**:

```java
@Component(qualifier = "archive")
public class ArchiveDatabase {
}
```

To inject it, use the same class and the same qualifier:

```java
@Component
public class ArchiveService {

    public ArchiveService(@Dependency(qualifier = "archive") ArchiveDatabase database) {
    }

}
```

From a context, use `context.get(ArchiveDatabase.class, "archive")`.

### Inject an interface

A component is not registered under the interfaces that it implements. If a constructor asks for `Storage` and only `FileStorage implements Storage` is a component, the build reports a missing dependency. You can:

- ask for `FileStorage` in the constructor, or
- add a [manual binding](bindings.md#combine-with-components) for `Storage`.

## Optional dependencies

By default, a dependency is required. An optional dependency is `null` when the bean does not exist:

```java
@Component
public class Notifier {

    private final MailClient mail;

    public Notifier(@Dependency(relation = BeanRelation.OPTIONAL) MailClient mail) {
        this.mail = mail;
    }

    public void send(String text) {
        if (mail != null) mail.send(text);
    }

}
```

## Where a dependency comes from

:::note

`relation` is available since version `0.2.0`. In `0.1.0`, use `@Dependency(link = DependencyLink.OPTIONAL)` for every bean that is not a component of the same project.

:::

The processor knows only the components of the project that it compiles. If a bean comes from somewhere else, say so with `relation`:

| Relation | The bean is | If it is missing |
|---|---|---|
| `REQUIRED` (default) | a component of this project | The build fails |
| `OPTIONAL` | anywhere, or nowhere | It is `null` |
| `EXTERNAL` | in another context, such as [another module](modules/index.md#use-another-module) | The context does not start |
| `PROVIDED` | in the same context, but [added by hand](bindings.md#combine-with-components) or [by the host](modules/api-packages.md#add-a-bean-to-every-module) | `build()` of the context fails |

```java
@Component
public class OrderService {

    public OrderService(
            Database database,                                              // a component of this project
            @Dependency(relation = BeanRelation.EXTERNAL) Greeter greeter,  // from another module
            @Dependency(relation = BeanRelation.PROVIDED) ModuleConfig config // added by the host
    ) {
    }

}
```

Only an `OPTIONAL` dependency can be `null`. The error for a missing `EXTERNAL` or `PROVIDED` bean lists all missing beans at once, also those that only lazy components need.

A component of the same project cannot be `EXTERNAL` or `PROVIDED`. The build reports this as an error.

## Scopes

| Scope | What you get |
|---|---|
| `SINGLETON` (default) | One instance in the context. It can be requested from several threads |
| `PROTOTYPE` | A new instance for every request |

```java
@Component(scope = ScopeType.PROTOTYPE)
public class ReportBuilder {
}
```

:::note

MeshDI does not keep prototype instances. Their `PRE_DESTROY` methods are never called, so the code that requests a prototype must close it.

:::

## Lazy and eager

A component is created when something needs it for the first time. An eager singleton is created when the context starts, which is useful for components that do work on their own, such as a scheduler:

```java
@Component(init = InitializationStrategy.EAGER)
public class CleanupJob {
}
```

Eager beans are created in the order of their dependencies.

## Lifecycle events

```java
@Component
public class ConnectionPool {

    @OnLifecycleEvent(BeanLifecycleEventType.POST_CONSTRUCT)
    public void open() {
    }

    @OnLifecycleEvent(BeanLifecycleEventType.PRE_DESTROY)
    public void close() {
    }

}
```

- `POST_CONSTRUCT` runs after the constructor and before anyone else gets the bean. If it throws, the bean is not stored, and the next request tries again.
- `PRE_DESTROY` runs when the context is disposed. A bean is destroyed before the beans that it depends on.

The method must return `void` and have no parameters, and it cannot be private or static. Methods that are inherited from a superclass are ignored, so declare them in the component itself.

A singleton that implements `Disposable` is also disposed, after its `PRE_DESTROY` methods.

If a bean fails to be destroyed, the error is logged and the other beans are still destroyed. To handle these errors yourself, set a sink:

```java
Context context = SimpleContextBootstrap.bootstrap(Main.class.getClassLoader())
        .id("app")
        .destroyFailureSink(failure -> System.err.println(failure.message()))
        .build();
```

## The context

| State | How it gets there | What works |
|---|---|---|
| `CREATED` | `build()` | Beans can be requested, but eager beans are not created yet |
| `STARTED` | `start()` | Everything |
| `DISPOSED` | `dispose()` | Nothing. A disposed context cannot be started again |

A context cannot be changed after `build()`. To get a bean:

```java
UserService users = context.get(UserService.class);              // throws if there is no such bean
Optional<MailClient> mail = context.resolver().find(key(MailClient.class)); // empty if there is no such bean
```

`key` is a static method of `me.bottdev.kern.commons.key.KeyUtils`.
