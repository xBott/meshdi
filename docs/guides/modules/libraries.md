---
title: Libraries
sidebar_position: 5
description: Let modules download the libraries that they need, shared or isolated.
---

# Libraries

A module can name the libraries that it needs. They are downloaded from Maven repositories when the module is prepared, so the jar stays small:

```java title="tool/src/main/java/com/example/tool/Tool.java"
package com.example.tool;

import com.google.gson.Gson;
import me.bottdev.meshdi.api.InitializationStrategy;
import me.bottdev.meshdi.api.annotations.Component;
import me.bottdev.meshdi.moduleit.api.annotations.Library;
import me.bottdev.meshdi.moduleit.api.annotations.Module;
import me.bottdev.meshdi.moduleit.api.library.LibraryScope;
import org.apache.commons.lang3.StringUtils;

import java.util.Map;

@Component(init = InitializationStrategy.EAGER)
@Module(
        id = "tool",
        version = "1.0.0",
        libraries = {
                @Library("com.google.code.gson:gson:2.11.0"),
                @Library(value = "org.apache.commons:commons-lang3:3.17.0", scope = LibraryScope.ISOLATED)
        }
)
public class Tool {

    public Tool() {
        System.out.println(StringUtils.capitalize("tool") + " " + new Gson().toJson(Map.of("ready", true)));
    }

}
```

Add the same libraries to the build script as `compileOnly`. Dependencies of a library are downloaded too.

:::tip

With the [Gradle plugin](gradle-plugin.md#libraries) you write a library only once, as `sharedLibrary` or `isolatedLibrary` in the build script.

:::

## Shared or isolated

| | `SHARED` (default) | `ISOLATED` |
|---|---|---|
| Who uses it | All modules | Only this module |
| Version | One for everybody. If modules ask for different versions, the highest one is used | Exactly the one that the module asks for |
| Repositories | Only those of the host | Those of the host, then those of the module |
| Memory | Stays loaded until the application ends | Freed when the module is unloaded |

Use `SHARED` for common libraries, and for a library whose types are passed between modules. Use `ISOLATED` when the module needs its own version.

Once a shared library is loaded, its version does not change. If a module that is loaded later asks for another version, it gets the loaded one, and the conflict is reported as a warning.

A library that is already in `apiPackages` always comes from the host.

## Repositories

The host decides where libraries come from:

```java
MavenResolverLibraryLoader libraries = MavenResolverLibraryLoader.builder()
        .localRepository(Path.of("libraries"))
        .repository(new RepositoryDeclaration("maven-central", "https://repo.maven.apache.org/maven2/"))
        .build();
```

`localRepository` is the folder where downloaded files are kept. With `offline(true)`, only this folder is used. Close the loader when the application ends.

A module can add a repository for its **isolated** libraries:

```java
@Module(
        id = "tool",
        version = "1.0.0",
        repositories = @Repository(id = "company", url = "https://repo.example.com/releases"),
        libraries = @Library(value = "com.example:private-lib:1.0.0", scope = LibraryScope.ISOLATED)
)
public class PrivateTool {
}
```

The address must use `https`. The id must not be one that the host uses for another address. To allow only some repositories, set a policy in the host:

```java
MavenResolverLibraryLoader libraries = MavenResolverLibraryLoader.builder()
        .localRepository(Path.of("libraries"))
        .repository(new RepositoryDeclaration("maven-central", "https://repo.maven.apache.org/maven2/"))
        .moduleRepositoryPolicy(repository -> repository.isSecure()
                && repository.url().startsWith("https://repo.example.com/"))
        .build();
```

Your policy replaces the default one, so keep the `isSecure()` check.

## If a download fails

Only the modules that need the library fail. They stay in the state `RESOLVED`, so you can call `prepareAll()` again later. The diagnostics that begin with `library_load_` say which library and which repository failed.
