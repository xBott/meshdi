package me.bottdev.meshdi.moduleit.api.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/// Annotation that declares a module.
/// Used for [me.bottdev.meshdi.moduleit.api.ModuleDescriptor] generation.
///
/// Every value can also come from the build script, with the MeshDI plugin for Gradle.
/// The annotation itself is always needed.
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.SOURCE)
public @interface Module {

    /// Id of the module. Other modules use it to depend on this one.
    /// Can be left out if the build sets it.
    String id() default "";

    /// Full version of the module, such as `1.0.0`.
    /// Can be left out if the build sets it, as the MeshDI plugin for Gradle does.
    String version() default "";

    /// Range of application versions that the module works with, such as `>=1.0.0 <2.0.0`.
    /// If it is left out, the range of the build is used, or `*` if the build has none either.
    String apiVersion() default "";
    DependsOn[] dependencies() default {};
    String[] exports() default {};
    Repository[] repositories() default {};
    Library[] libraries() default {};

}
