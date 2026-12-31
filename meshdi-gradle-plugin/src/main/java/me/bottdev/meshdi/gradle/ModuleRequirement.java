package me.bottdev.meshdi.gradle;

import java.io.Serializable;

/// Describes what a module needs from another module.
///
/// @param version the range of versions that are accepted
/// @param link whether the other module must be present
/// @param order when this module starts, compared with the other one
public record ModuleRequirement(
        String version,
        DependencyLink link,
        DependOrder order
) implements Serializable {

    static ModuleRequirement required(String version) {
        return new ModuleRequirement(version, DependencyLink.REQUIRED, DependOrder.AFTER);
    }

}
