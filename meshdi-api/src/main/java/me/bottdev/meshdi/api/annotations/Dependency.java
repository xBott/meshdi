package me.bottdev.meshdi.api.annotations;

import me.bottdev.kern.dependency.DependOrder;
import me.bottdev.meshdi.api.BeanRelation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/// Provides additional configuration for an injected dependency.
///
/// Can be applied to a constructor parameter to specify
/// qualifiers, the relation to the dependency (e.g., required or optional), and initialization order.
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface Dependency {

    /// An optional string qualifier to identify the specific bean if multiple
    /// beans of the same type exist.
    String qualifier() default "";

    /// Specifies where the dependency comes from and whether it can be missing.
    /// Defaults to [BeanRelation#REQUIRED].
    BeanRelation relation() default BeanRelation.REQUIRED;

    /// Specifies the initialization order relative to the dependency.
    /// Defaults to [DependOrder#AFTER] (i.e., this component is initialized after the dependency).
    DependOrder order() default DependOrder.AFTER;
}
