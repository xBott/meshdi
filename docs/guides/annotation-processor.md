---
title: Annotation processor
sidebar_position: 5
description: What the MeshDI processors check and generate when you compile.
---

# Annotation processor

MeshDI has two annotation processors:

| Artifact | Reads | Writes |
|---|---|---|
| `meshdi-processor` | `@Component` | A definition class for each component, and a list of them |
| `meshdi-moduleit-processor` | `@Module` | The file `META-INF/meshdi-module` |

An application needs only the first one. A module needs both. They run only if you add them as `annotationProcessor`, in every Gradle project that has components.

## What is generated

For this component:

```java
@Component
public class UserService {

    public UserService(Database database) {
    }

}
```

the processor writes this class (shortened):

```java
public final class UserServiceDefinition implements ComponentDefinition<UserService> {

    @Override
    public BindingBuilder<UserService> create() {
        FactoryBinding.Builder<UserService> builder = FactoryBinding.builder(KeyUtils.key(UserService.class));
        builder.dependsOn(KeyUtils.key(Database.class), BeanRelation.REQUIRED, DependOrder.AFTER);
        builder.factory(resolver -> {
            Database dependency0 = resolver.get(KeyUtils.key(Database.class));
            return new UserService(dependency0);
        });
        builder.lazy().singleton();
        return builder;
    }

}
```

The component is created with a normal constructor call, without reflection. You can read the generated classes in `build/generated/sources/annotationProcessor`.

The names of all definitions are written to `META-INF/services/me.bottdev.meshdi.api.ComponentDefinition`. `SimpleContextBootstrap` reads this list with a `ServiceLoader`.

## What is checked

The build fails if:

- a required dependency is missing, or components depend on each other in a circle
- an `EXTERNAL` or `PROVIDED` dependency is a component of the same project
- a component has several constructors and not exactly one of them has `@Inject`
- a lifecycle method is private or static, has parameters, or does not return `void`
- `@Component` is on something that is not a class
- a project has more than one `@Module`
- a version range, a library or a repository of a module is not valid

[Troubleshooting](../troubleshooting.md#compile-errors) explains the messages.

## What is not checked

- **Beans from outside the project.** The processor sees only components of the project that it compiles. Mark every other bean with its [relation](components.md#where-a-dependency-comes-from). `PROVIDED` beans are checked when the context is built, and `EXTERNAL` beans when it starts.
- **Manual bindings.** They are checked when `build()` runs.
- **The version of a module.** An invalid one, such as `version = "1.x"`, compiles, and the jar is rejected when the application resolves it. Use a full version, such as `1.0.0`.
- **Nested classes.** A component inside another class compiles, but the context cannot find it. Use top-level classes.

## Several projects and fat jars

Each jar has its own list of components. `SimpleContextBootstrap` loads the lists of all jars that the class loader sees, so components from several projects end up in one context.

If you build one fat jar, the lists must be merged. Otherwise one overwrites the others, and components are missing without an error. With the Shadow plugin:

```kotlin title="build.gradle.kts"
tasks.shadowJar {
    mergeServiceFiles()
}
```
