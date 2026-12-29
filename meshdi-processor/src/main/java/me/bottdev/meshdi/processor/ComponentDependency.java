package me.bottdev.meshdi.processor;

import me.bottdev.kern.dependency.DependOrder;
import me.bottdev.kern.dependency.DependencyLink;
import me.bottdev.kern.dependency.DependencyRequest;
import me.bottdev.meshdi.api.BeanRelation;

record ComponentDependency(
        String key,
        BeanRelation relation,
        DependOrder order
) implements DependencyRequest<String> {

    /// Only a [BeanRelation#REQUIRED] dependency must be a component of the compiled project.
    ///
    /// This is not [BeanRelation#link()], because a [BeanRelation#PROVIDED] bean is unknown at compile time.
    @Override
    public DependencyLink link() {
        return relation == BeanRelation.REQUIRED ? DependencyLink.REQUIRED : DependencyLink.OPTIONAL;
    }

    /// Checks if the bean must come from outside the compiled project.
    boolean isFromOutside() {
        return relation == BeanRelation.EXTERNAL || relation == BeanRelation.PROVIDED;
    }

}
