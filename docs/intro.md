---
slug: /
title: Overview
sidebar_position: 1
description: What MeshDI is, when to use it and what state it is in.
---

# MeshDI

MeshDI is a dependency injection framework for Java. It does three things:

- **It checks dependencies at compile time.** An annotation processor finds your components, reports missing and circular dependencies as compile errors, and generates the code that creates them.
- **It connects contexts into a graph.** Each context has its own beans and sees only the contexts you connect it to. This graph is called the mesh.
- **It loads modules while the application runs.** A module is a jar with its own class loader and its own context. You can start, stop and unload it without restarting the application.

You can use the first part alone, and add the mesh and modules later if you need.

## When to use it

MeshDI fits an application that loads plugins into one process, such as a server, a bot or a tool with extensions, when you want the plugins to share beans through dependency injection.

It is probably not what you need when:

- **You have an ordinary service without plugins.** A framework with a larger ecosystem gives you more, such as configuration, web and database integration. MeshDI has none of these.
- **You run plugins that you do not trust.** Modules are isolated by class loader, not by permissions. A module can do everything that the application can do.

## Status

The current version is **0.2.0**. The [changelog](changelog.md) lists what is new.

:::warning

MeshDI is still in development. Until `1.0.0`, a minor version can contain breaking changes. Read the changelog before you update.

:::

MeshDI needs **Java 25** or newer.

## Artifacts

All artifacts have the group `me.bottdev`.

| Artifact | What it does |
|---|---|
| `meshdi-core` | Contexts, bindings, scopes and the mesh |
| `meshdi-processor` | Annotation processor for components |
| `meshdi-moduleit-core` | Loads, starts, stops and unloads modules. Includes `meshdi-core` |
| `meshdi-moduleit-processor` | Annotation processor that writes the descriptor of a module into its jar |

`meshdi-api` and `meshdi-moduleit-api` contain the shared interfaces and annotations. They are added automatically, except in a module, which [uses `meshdi-moduleit-api` directly](guides/modules/index.md#build-script).

## Where to go next

- [Getting started](getting-started.md): install MeshDI and run a first example.
- [Components and scopes](guides/components.md): the part that you use the most.
- [Modules](guides/modules/index.md): write a module and load it.
- [Reference](reference.md): all annotations and options on one page.
- [Troubleshooting](troubleshooting.md): what an error means and how to fix it.
