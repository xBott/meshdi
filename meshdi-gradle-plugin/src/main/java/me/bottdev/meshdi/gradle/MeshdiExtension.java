package me.bottdev.meshdi.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.Provider;

import java.util.HashSet;
import java.util.Set;

/// Options of the MeshDI plugin, set in the `meshdi` block of a build script.
public abstract class MeshdiExtension {

    private final Set<String> moduleIds = new HashSet<>();

    /// Creates the options. Gradle calls it.
    public MeshdiExtension() {}

    /// Returns the version of the MeshDI artifacts that the plugin adds to the project.
    /// Defaults to the version of the plugin.
    ///
    /// @return the version of MeshDI
    public abstract Property<String> getVersion();

    /// Returns the id of the module. If `@Module` has an `id` too, both must be the same.
    ///
    /// @return the id of the module
    public abstract Property<String> getId();

    /// Returns the version of the module. Used if `@Module` has no `version`.
    /// Defaults to the version of the project.
    ///
    /// @return the version of the module
    public abstract Property<String> getModuleVersion();

    /// Returns the packages that other modules can use. They are added to the ones of `@Module`.
    ///
    /// @return the packages that are added with [#exports]
    public abstract ListProperty<String> getExportedPackages();

    /// Lets other modules use the classes of some packages.
    ///
    /// @param packages the full names of the packages
    public void exports(String... packages) {
        getExportedPackages().addAll(packages);
    }

    /// Returns the range of application versions that the module works with, such as `>=1.0.0 <2.0.0`.
    /// Used if `@Module` has no `apiVersion`.
    ///
    /// For the version of the project write `project.version`. A plain `version` is [#getVersion] here.
    ///
    /// @return the range of application versions
    public abstract Property<String> getApiVersion();

    /// Returns what the module needs from other modules by their id.
    ///
    /// @return the modules that are added with `dependsOn`
    public abstract MapProperty<String, ModuleRequirement> getModules();

    /// Adds a required dependency on another module in any version.
    ///
    /// @param id the id of the other module
    public void dependsOn(String id) {
        dependsOn(id, "*");
    }

    /// Adds a required dependency on another module.
    ///
    /// @param id the id of the other module
    /// @param version the range of versions, such as `^1.0.0` or `project.version`
    public void dependsOn(String id, Object version) {
        dependsOn(id, version, DependencyLink.REQUIRED);
    }

    /// Adds a dependency on another module, which starts before this one.
    ///
    /// @param id the id of the other module
    /// @param version the range of versions, such as `^1.0.0` or `project.version`
    /// @param link whether the other module must be present
    public void dependsOn(String id, Object version, DependencyLink link) {
        dependsOn(id, version, link, DependOrder.AFTER);
    }

    /// Adds a dependency on another module. It has the same options as `@DependsOn`.
    ///
    /// Use it for a module without a jar, such as a virtual module of the application, or to change what the plugin
    /// writes for a `moduleDependency` with the same id.
    ///
    /// @param id the id of the other module
    /// @param version the range of versions, such as `^1.0.0` or `project.version`
    /// @param link whether the other module must be present
    /// @param order when this module starts, compared with the other one
    public void dependsOn(String id, Object version, DependencyLink link, DependOrder order) {
        // Without this check, a plain "version" would silently be the version of MeshDI.
        if (version instanceof Provider<?>) throw new GradleException("The version of module \"" + id
                + "\" in the meshdi block must be a text. For the version of the project use project.version, "
                + "because version is the version of MeshDI here.");
        if (!moduleIds.add(id)) throw new GradleException(
                "The meshdi block has more than one dependsOn for the module \"" + id + "\".");
        getModules().put(id, new ModuleRequirement(version.toString(), link, order));
    }

    /// Returns the urls of the repositories for isolated libraries by their id.
    /// The repositories of the project are added to them.
    ///
    /// @return the repositories that are set with [#repository]
    public abstract MapProperty<String, String> getRepositories();

    /// Adds a repository for the isolated libraries of the module. Needed only for repositories that are declared in
    /// `settings.gradle.kts`, because the plugin cannot see them.
    ///
    /// @param id the id of the repository
    /// @param url the address, which must use `https` and must not contain a user or a password
    public void repository(String id, String url) {
        if (!url.equals(ModuleRepositories.publicUrl(url))) throw new GradleException("Repository \"" + id
                + "\" of the meshdi block must have an https address without a user, a password or a query.");
        getRepositories().put(id, url);
    }

}
