package me.bottdev.meshdi.gradle;

/// Says whether a module can work without another module.
///
/// Has the same names as `DependencyLink` of Kern, which the plugin cannot use, because that class needs a newer
/// Java version than Gradle.
public enum DependencyLink {

    /// The other module must be present.
    REQUIRED,

    /// The other module can be missing.
    OPTIONAL

}
