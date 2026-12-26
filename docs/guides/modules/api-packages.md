---
title: API packages
sidebar_position: 4
description: Decide which classes of the application modules can use, and share beans with them.
---

# API packages

A module does not see the classes of the host. It sees only the packages that the host lists in `apiPackages`. This way you decide what your API is, and a module can use its own version of a library that the host also uses.

## Share classes

Put the API for modules in its own package, best in its own Gradle project, so that modules can compile against it:

```java title="host-api/src/main/java/com/example/host/api/Announcer.java"
package com.example.host.api;

public interface Announcer {

    void announce(String text);

}
```

Then add the package to the environment:

```java
ModuleLoadEnvironment environment = SimpleModuleLoadEnvironment.builder()
        .apiVersion(Semver.parse("1.0.0"))
        .apiLoader(Main.class.getClassLoader())
        .apiPackages(Set.of("me.bottdev.meshdi", "me.bottdev.kern", "com.example.host.api"))
        .exportRegistry(new SimpleModuleExportRegistry())
        .diagnosticSinkFactory(diagnostics)
        .build();
```

A package here includes its subpackages. If your API uses types from a library, such as SLF4J, list the package of that library too. Then the host and the modules use the same classes.

A module gets the API as `compileOnly`, like the API of MeshDI. If you pack a copy into the jar, it is ignored.

## Share beans

`apiPackages` shares classes, not objects. To share a bean, give the manager a virtual module, which is a module without a jar. It wraps a context of the host:

```java
Context hostContext = new SimpleContextBuilder()
        .id("host")
        .<Announcer>constant(key(Announcer.class), text -> System.out.println("[host] " + text))
        .build();
hostContext.start();

ModuleRepository host = new VirtualModuleRepository(
        VirtualModuleHandle.builder()
                .descriptor(VirtualModuleDescriptor.builder()
                        .id("host")
                        .semver(Semver.parse("1.0.0"))
                        .build())
                .context(hostContext)
                .persistent(true)
                .build()
);

manager.resolve(new CompositeModuleRepository(host, new LocalModuleRepository(Path.of("modules"))));
```

The id of the context and the id of the module must be the same.

- `persistent(true)` means that `unloadAll` skips this module.
- The context is not disposed when the module stops, unless you set `disposeOnStop(true)`. Dispose it yourself when the application ends.

A module uses the bean in the same way as a bean of another module:

```java title="alarm/src/main/java/com/example/alarm/Alarm.java"
package com.example.alarm;

import com.example.host.api.Announcer;
import me.bottdev.kern.dependency.DependencyLink;
import me.bottdev.meshdi.api.InitializationStrategy;
import me.bottdev.meshdi.api.annotations.Component;
import me.bottdev.meshdi.api.annotations.Dependency;
import me.bottdev.meshdi.moduleit.api.annotations.DependsOn;
import me.bottdev.meshdi.moduleit.api.annotations.Module;

@Component(init = InitializationStrategy.EAGER)
@Module(id = "alarm", version = "1.0.0", dependencies = @DependsOn(id = "host"))
public class Alarm {

    public Alarm(@Dependency(link = DependencyLink.OPTIONAL) Announcer announcer) {
        announcer.announce("Alarm is ready");
    }

}
```

## Where a class comes from

When a module needs a class, these places are searched in order:

| Order | Place | Which classes |
|---|---|---|
| 1 | The JDK | `java.*` and other JDK packages |
| 2 | The host | Packages in `apiPackages` and their subpackages |
| 3 | Other modules | Exported packages of modules in `@DependsOn` |
| 4 | The module | Its own jar and its [isolated libraries](libraries.md) |
| 5 | Shared libraries | Libraries that all modules share |

If the class is in none of them, the module gets a `ClassNotFoundException` that names the module and its dependencies, or a `NoClassDefFoundError`.

Resources follow the same rules. A module can read resources of the host only from folders that match `apiPackages`, so it cannot read the configuration files of the host by accident.
