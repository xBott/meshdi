package me.bottdev.meshdi.gradle;

/// Decides who uses a library of a module when the application runs.
///
/// Has the same names as `LibraryScope` of `meshdi-moduleit-api`, which the plugin cannot use, because that class
/// needs a newer Java version than Gradle.
public enum LibraryScope {

    /// One copy of the library for all modules.
    SHARED("sharedLibrary"),

    /// A copy of the library only for this module.
    ISOLATED("isolatedLibrary");

    private final String configuration;

    LibraryScope(String configuration) {
        this.configuration = configuration;
    }

    /// Returns the name of the Gradle configuration for libraries with this scope.
    ///
    /// @return the name of the configuration
    public String configuration() {
        return configuration;
    }

}
