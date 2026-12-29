package me.bottdev.meshdi.moduleit.api;

import me.bottdev.meshdi.api.ContextBuilder;

/// Lets the host add its own bindings to the context of every module, such as a configuration service per module.
///
/// The bindings belong to the context of the module: every module gets its own beans, they are destroyed
/// when the module stops, and are created again when it starts again.
///
/// ```java
/// SimpleModuleManager.builder()
///         .contextCustomizer((module, context) -> context.factory(
///                 key(ModuleConfig.class),
///                 binding -> binding.factory(_ -> new ModuleConfig(module.descriptor().id()))
///         ))
/// ```
///
/// Virtual modules are not customized, because the host has already built their context.
@FunctionalInterface
public interface ModuleContextCustomizer {

    /// Adds bindings to the context of a module that is being started.
    ///
    /// Runs on every start, after the components of the module are found and before its context is built.
    /// The class loader of the module is available and is the context class loader of the current thread,
    /// but [ModuleHandle#context()] is still `null`.
    ///
    /// An exception fails the start of this module only. Binding a key that the module already binds throws
    /// a [me.bottdev.meshdi.api.exceptions.DuplicateBindingException],
    /// use [ContextBuilder#override] to replace the binding of the module on purpose.
    ///
    /// @param module the module that is being started. Do not keep it after the module is unloaded
    /// @param context the builder of the module's context. The manager sets its id afterwards
    void customize(ModuleHandle module, ContextBuilder context);

}
