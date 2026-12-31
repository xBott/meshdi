package me.bottdev.meshdi.moduleit.api.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/// Annotation that declares a module.
/// Used for [me.bottdev.meshdi.moduleit.api.ModuleDescriptor] generation.
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.SOURCE)
public @interface Module {

    String id();

    /// Full version of the module, such as `1.0.0`.
    /// Can be left out if the build sets it, as the MeshDI plugin for Gradle does.
    String version() default "";
    String apiVersion() default "*";
    DependsOn[] dependencies() default {};
    String[] exports() default {};
    Repository[] repositories() default {};
    Library[] libraries() default {};

}
