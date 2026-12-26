---
title: The mesh
sidebar_position: 3
description: Connect several contexts so that they can use each other's beans.
---

# The mesh

A mesh connects contexts. Every context keeps its own beans, and it can use beans only from the contexts that it sees.

[Modules](modules/index.md) use a mesh for you, with one context for each module. You need this page if you connect contexts yourself, or want to know how modules find each other's beans.

## Connect two contexts

```java
DagContextMesh mesh = new DagContextMesh();

Context core = mesh.register(MeshRegistration.builder(
        new SimpleContextBuilder()
                .id("core")
                .constant(key(String.class, "app-name"), "Shop")
                .build()
).build());

Context orders = mesh.register(MeshRegistration.builder(
        new SimpleContextBuilder()
                .id("orders")
                .build()
).sees("core").build());

core.start();
orders.start();

String name = orders.get(key(String.class, "app-name")); // Shop
```

A context must be registered after the contexts that it sees. This also makes cycles impossible.

:::warning Use the context that `register` returns

`register` returns a view of your context that can look into the mesh. The original context still works, but it finds only its own beans. Start and use the view.

:::

## How a bean is found

1. The context looks at its own bindings. If the key is there, that bean is used.
2. If not, it looks at all contexts that it sees, directly or through other contexts.
3. If exactly one of them has the key, that bean is used. It is created and kept by the context that owns it.
4. If several have the key, a `MeshAmbiguousLookupException` is thrown. MeshDI does not choose one for you. Use a qualifier, or let the context see less.

In this example `orders` sees `core` through `billing`:

```text
orders ──sees──▶ billing ──sees──▶ core
```

## Depend on a bean of another context

A context is checked when it is built, before it joins the mesh. A required dependency on a bean from another context therefore fails. Mark it as optional:

```java
public class OrderService {

    private final String appName;

    public OrderService(
            @Dependency(qualifier = "app-name", link = DependencyLink.OPTIONAL) String appName
    ) {
        this.appName = appName;
    }

}
```

In a factory, use `dependsOn(key, DependencyLink.OPTIONAL)`.

If the other context is missing, the value is `null`.

## Remove a context

```java
MeshUnregisterCommand command = mesh.planUnregister("core", MeshContextSelectionStrategies.CASCADE);

System.out.println(command.ordered()); // [orders, core]
command.execute();
```

`planUnregister` changes nothing. It shows which contexts would be removed, and `CASCADE` includes every context that sees the removed one.

:::note

`execute` only takes the contexts out of the mesh. It does not dispose them, so call `dispose()` on each one that you no longer need.

:::

`mesh.dispose()` disposes all contexts, in the opposite order of their registration.

## Look at the graph

| Method | Result |
|---|---|
| `getVisibleContexts(id)` | Contexts that this one sees directly |
| `getTransitiveContexts(id)` | Contexts that it sees directly or through others |
| `getDependingContexts(id)` | Contexts that see this one directly |
| `canLookup(id, key)` | Whether a visible context has the key |

A mesh can be used from several threads. Lookups do not lock.
