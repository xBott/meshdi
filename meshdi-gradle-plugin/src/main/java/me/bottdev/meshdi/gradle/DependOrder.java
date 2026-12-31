package me.bottdev.meshdi.gradle;

/// Says when a module starts, compared with a module that it depends on.
///
/// Has the same names as `DependOrder` of Kern, which the plugin cannot use, because that class needs a newer
/// Java version than Gradle.
public enum DependOrder {

    /// This module starts after the other one.
    AFTER,

    /// This module starts before the other one.
    BEFORE

}
