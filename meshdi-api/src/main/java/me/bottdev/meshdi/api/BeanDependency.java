package me.bottdev.meshdi.api;

import lombok.NonNull;
import me.bottdev.kern.commons.key.TypedKey;
import me.bottdev.kern.dependency.DependOrder;
import me.bottdev.kern.dependency.DependencyLink;
import me.bottdev.kern.dependency.DependencyRequest;

/// Describes a bean that another bean needs.
///
/// @param key the key of the needed bean
/// @param relation where the bean comes from, and whether it can be missing
/// @param order the initialization order relative to the needed bean
public record BeanDependency(
        @NonNull TypedKey<?> key,
        @NonNull BeanRelation relation,
        @NonNull DependOrder order
) implements DependencyRequest<TypedKey<?>> {

    @Override
    public DependencyLink link() {
        return relation.link();
    }

}
