package me.bottdev.meshdi.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;

/// Options of the MeshDI plugin, set in the `meshdi` block of a build script.
public abstract class MeshdiExtension {

    /// Creates the options. Gradle calls it.
    public MeshdiExtension() {}

    /// Returns the version of the MeshDI artifacts that the plugin adds to the project.
    /// Defaults to the version of the plugin.
    ///
    /// @return the version of MeshDI
    public abstract Property<String> getVersion();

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
