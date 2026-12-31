package me.bottdev.meshdi.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.Dependency;
import org.gradle.api.artifacts.DependencyArtifact;
import org.gradle.api.artifacts.ExternalModuleDependency;
import org.gradle.api.artifacts.FileCollectionDependency;
import org.gradle.api.artifacts.ModuleVersionIdentifier;
import org.gradle.api.artifacts.component.ModuleComponentSelector;
import org.gradle.api.artifacts.result.DependencyResult;
import org.gradle.api.artifacts.result.ResolvedComponentResult;
import org.gradle.api.artifacts.result.ResolvedDependencyResult;
import org.gradle.api.attributes.Category;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/// Reads the libraries of a module from Gradle configurations.
final class ModuleLibraries {

    private ModuleLibraries() {}

    /// Lists the libraries of a configuration as `group:name` or `group:name:classifier`.
    ///
    /// The version is left out, because it can come from another place, such as a platform.
    static List<String> declaredIn(Configuration configuration) {
        List<String> libraries = new ArrayList<>();
        for (Dependency dependency : configuration.getAllDependencies()) {
            String label = dependency instanceof FileCollectionDependency ? "on files" : dependency.getName();
            if (!(dependency instanceof ExternalModuleDependency library)) throw new GradleException(
                    "Dependency " + label + " of " + configuration.getName()
                            + " cannot be a library, because the application downloads libraries from a Maven repository. "
                            + "Use moduleDependency for another module, or implementation for code that you put "
                            + "into the jar yourself.");
            if (isPlatform(library)) continue;

            String name = library.getGroup() + ":" + library.getName();
            if (!library.isTransitive() || !library.getExcludeRules().isEmpty()) throw new GradleException(
                    "Library " + name + " uses exclude, isTransitive = false or an @ in its version. The application "
                            + "cannot do the same: it always downloads a library with all its dependencies.");
            if (library.getArtifacts().isEmpty()) libraries.add(name);
            for (DependencyArtifact artifact : library.getArtifacts()) {
                if (!artifact.getType().equals("jar")) throw new GradleException(
                        "Library " + name + " has the type " + artifact.getType() + ", but a library must be a jar.");
                libraries.add(artifact.getClassifier() == null ? name : name + ":" + artifact.getClassifier());
            }
        }
        return libraries;
    }

    /// A platform only gives versions to other libraries.
    private static boolean isPlatform(ExternalModuleDependency dependency) {
        Category category = dependency.getAttributes().getAttribute(Category.CATEGORY_ATTRIBUTE);
        return category != null && !category.getName().equals(Category.LIBRARY);
    }

    /// Maps the `group:name` of every direct dependency to the coordinates that Gradle has chosen for it.
    static Map<String, String> resolvedCoordinates(ResolvedComponentResult root) {
        Map<String, String> coordinates = new TreeMap<>();
        for (DependencyResult result : root.getDependencies()) {
            if (result.isConstraint()
                    || !(result instanceof ResolvedDependencyResult resolved)
                    || !(resolved.getRequested() instanceof ModuleComponentSelector requested)) continue;
            ModuleVersionIdentifier selected = resolved.getSelected().getModuleVersion();
            if (selected == null) continue;
            coordinates.put(requested.getGroup() + ":" + requested.getModule(),
                    selected.getGroup() + ":" + selected.getName() + ":" + selected.getVersion());
        }
        return coordinates;
    }

}
