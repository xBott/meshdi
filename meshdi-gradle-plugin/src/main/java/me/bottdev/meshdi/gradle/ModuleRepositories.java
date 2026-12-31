package me.bottdev.meshdi.gradle;

import org.gradle.api.artifacts.dsl.RepositoryHandler;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Map;
import java.util.TreeMap;

/// Reads the repositories of a project that an application can use too.
final class ModuleRepositories {

    private ModuleRepositories() {}

    /// Returns the urls of the Maven repositories with `https` by their name in Gradle.
    /// Local repositories are left out, and credentials are never read.
    static Map<String, String> of(RepositoryHandler repositories) {
        Map<String, String> urls = new TreeMap<>();
        repositories.withType(MavenArtifactRepository.class).forEach(repository -> {
            String url = publicUrl(repository.getUrl().toString());
            if (url != null) urls.put(repository.getName(), url);
        });
        return urls;
    }

    /// Returns the url without its user, password and query, or `null` if it is not a valid `https` url.
    /// These parts can contain secrets, and the result is written into the jar.
    static String publicUrl(String url) {
        try {
            URI uri = new URI(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) return null;
            if (uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null) return url;
            return new URI(uri.getScheme(), null, uri.getHost(), uri.getPort(), uri.getPath(), null, null).toString();
        } catch (URISyntaxException ex) {
            return null;
        }
    }

}
