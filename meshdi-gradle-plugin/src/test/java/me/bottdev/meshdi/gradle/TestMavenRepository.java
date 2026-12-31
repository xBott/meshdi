package me.bottdev.meshdi.gradle;

import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/// A Maven repository on disk, so that test builds need no network.
final class TestMavenRepository {

    private static final String ARTIFACT_PROPERTY = "meshdi.test.artifact.";

    private final Path directory;

    TestMavenRepository(Path directory) {
        this.directory = directory;
    }

    Path directory() {
        return directory;
    }

    /// Adds the artifacts of this build that the plugin uses. Their dependencies are added as artifacts
    /// of the group `fixture`.
    void addMeshdi(String version) throws IOException {
        for (String name : List.of("meshdi-moduleit-api", "meshdi-processor", "meshdi-moduleit-processor")) {
            List<Path> files = new ArrayList<>();
            for (String file : System.getProperty(ARTIFACT_PROPERTY + name).split(File.pathSeparator)) {
                files.add(Path.of(file));
            }
            // The first file is the jar of the project itself.
            StringBuilder dependencies = new StringBuilder();
            for (Path file : files.subList(1, files.size())) {
                String dependency = file.getFileName().toString().replaceAll("\\.jar$", "");
                add("fixture", dependency, "1", file, "");
                dependencies.append(dependency("fixture", dependency, "1"));
            }
            add("me.bottdev", name, version, files.getFirst(), dependencies.toString());
        }
    }

    /// Adds a jar that contains only the given text files.
    void addJar(String group, String name, String version, Map<String, String> content) throws IOException {
        Path jar = Files.createTempFile(name, ".jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            for (Map.Entry<String, String> file : content.entrySet()) {
                out.putNextEntry(new JarEntry(file.getKey()));
                out.write(file.getValue().getBytes());
                out.closeEntry();
            }
        }
        add(group, name, version, jar, "");
        Files.delete(jar);
    }

    /// Adds a library with the public class `library.<Name>`, whose method `text` returns the given text.
    void addLibrary(String group, String name, String version, String text) throws IOException {
        String className = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        Path sources = Files.createTempDirectory(name);
        Path source = Files.writeString(sources.resolve(className + ".java"),
                "package library; public class %s { public static String text() { return \"%s\"; } }"
                        .formatted(className, text));
        int exitCode = ToolProvider.getSystemJavaCompiler()
                .run(null, null, null, "-d", sources.toString(), source.toString());
        if (exitCode != 0) throw new IllegalStateException("Cannot compile " + source);

        Path jar = Files.createTempFile(name, ".jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new JarEntry("library/" + className + ".class"));
            Files.copy(sources.resolve("library").resolve(className + ".class"), out);
        }
        add(group, name, version, jar, "");
        Files.delete(jar);
    }

    /// Lists the versions of a library, which Gradle needs for a dynamic version such as `1.+`.
    void addVersionList(String group, String name, String... versions) throws IOException {
        Files.writeString(directory.resolve(group.replace('.', '/')).resolve(name).resolve("maven-metadata.xml"), """
                <metadata>
                  <groupId>%s</groupId>
                  <artifactId>%s</artifactId>
                  <versioning><versions><version>%s</version></versions></versioning>
                </metadata>
                """.formatted(group, name, String.join("</version><version>", versions)));
    }

    /// Adds a platform that only sets the version of one library.
    void addPlatform(String group, String name, String version, String library, String libraryVersion) throws IOException {
        Path target = Files.createDirectories(directory.resolve(group.replace('.', '/')).resolve(name).resolve(version));
        Files.writeString(target.resolve(name + "-" + version + ".pom"), """
                <project>
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>%s</groupId>
                  <artifactId>%s</artifactId>
                  <version>%s</version>
                  <packaging>pom</packaging>
                  <dependencyManagement><dependencies>%s</dependencies></dependencyManagement>
                </project>
                """.formatted(group, name, version, dependency(group, library, libraryVersion)));
    }

    private void add(String group, String name, String version, Path jar, String dependencies) throws IOException {
        Path target = Files.createDirectories(directory.resolve(group.replace('.', '/')).resolve(name).resolve(version));
        Path targetJar = target.resolve(name + "-" + version + ".jar");
        Files.copy(jar, targetJar, StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(target.resolve(name + "-" + version + ".pom"), """
                <project>
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>%s</groupId>
                  <artifactId>%s</artifactId>
                  <version>%s</version>
                  <dependencies>%s</dependencies>
                </project>
                """.formatted(group, name, version, dependencies));
        writeChecksum(targetJar);
        writeChecksum(target.resolve(name + "-" + version + ".pom"));
    }

    /// The library loader of MeshDI accepts only files with a checksum.
    private static void writeChecksum(Path file) throws IOException {
        try {
            byte[] checksum = MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(file));
            Files.writeString(file.resolveSibling(file.getFileName() + ".sha1"), HexFormat.of().formatHex(checksum));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String dependency(String group, String name, String version) {
        return "<dependency><groupId>%s</groupId><artifactId>%s</artifactId><version>%s</version></dependency>"
                .formatted(group, name, version);
    }

}
