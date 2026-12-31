package me.bottdev.meshdi.gradle;

import org.gradle.api.artifacts.dsl.DependencyHandler;

/// Adds the function `library` to the `dependencies` block of a build script.
///
/// ```kotlin
/// dependencies {
///     library("com.google.code.gson:gson:2.11.0", LibraryScope.ISOLATED)
/// }
/// ```
///
/// `sharedLibrary(...)` and `isolatedLibrary(...)` are short forms for the two scopes.
public class LibraryDependencies {

    private final DependencyHandler dependencies;

    LibraryDependencies(DependencyHandler dependencies) {
        this.dependencies = dependencies;
    }

    /// Adds a library that is shared between all modules, which is also the default of `@Library`.
    ///
    /// @param notation the library, such as `group:name:version` or an entry of a version catalog
    public void invoke(Object notation) {
        invoke(notation, LibraryScope.SHARED);
    }

    /// Adds a library. A Kotlin build script calls this method as `library(notation, scope)`.
    ///
    /// @param notation the library, such as `group:name:version` or an entry of a version catalog
    /// @param scope who uses the library
    public void invoke(Object notation, LibraryScope scope) {
        dependencies.add(scope.configuration(), notation);
    }

    /// Does the same as [#invoke(Object)] in a Groovy build script.
    ///
    /// @param notation the library, such as `group:name:version` or an entry of a version catalog
    public void call(Object notation) {
        invoke(notation);
    }

    /// Does the same as [#invoke(Object, LibraryScope)] in a Groovy build script.
    ///
    /// @param notation the library, such as `group:name:version` or an entry of a version catalog
    /// @param scope who uses the library
    public void call(Object notation, LibraryScope scope) {
        invoke(notation, scope);
    }

}
