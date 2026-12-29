package me.bottdev.meshdi.api;

import lombok.NonNull;
import me.bottdev.kern.dependency.DependencyLink;

/// Defines where a dependency of a bean comes from, and what happens when it is missing.
///
/// Only an [#OPTIONAL] dependency can be injected as `null`.
public enum BeanRelation {

    /// The bean belongs to the same project and the same context.
    ///
    /// Checked by the annotation processor for components, and when the context is built.
    REQUIRED(DependencyLink.REQUIRED),

    /// The bean can be missing, and is then injected as `null`. Nothing is checked.
    OPTIONAL(DependencyLink.OPTIONAL),

    /// The bean belongs to another context that is visible through the [ContextMesh], such as the context
    /// of another module.
    ///
    /// Checked when the context starts, before any eager bean is created.
    EXTERNAL(DependencyLink.OPTIONAL),

    /// The bean is added to the same context by hand, such as by the host of a module.
    ///
    /// Checked when the context is built. Never taken from another context.
    PROVIDED(DependencyLink.REQUIRED);

    private final DependencyLink link;

    BeanRelation(DependencyLink link) {
        this.link = link;
    }

    /// Returns the link that describes this relation in the dependency graph of one context.
    ///
    /// An [#EXTERNAL] dependency is never a part of that graph, so its link is [DependencyLink#OPTIONAL].
    /// Do not use the link to decide whether a dependency can be `null`.
    ///
    /// @return the link for the graph of the context
    public DependencyLink link() {
        return link;
    }

    /// Converts a link to the relation with the same meaning.
    ///
    /// @param link the link to convert
    /// @return [#REQUIRED] or [#OPTIONAL]
    public static BeanRelation of(@NonNull DependencyLink link) {
        return switch (link) {
            case REQUIRED -> REQUIRED;
            case OPTIONAL -> OPTIONAL;
        };
    }

}
