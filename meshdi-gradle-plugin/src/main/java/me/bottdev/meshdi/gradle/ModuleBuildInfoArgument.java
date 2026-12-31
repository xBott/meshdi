package me.bottdev.meshdi.gradle;

import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.process.CommandLineArgumentProvider;

import java.util.List;

/// Passes the file of [ModuleBuildInfoTask] to the annotation processor.
///
/// Only the content of the file is an input of the compilation, so its result can be reused from the build cache
/// in another directory.
public abstract class ModuleBuildInfoArgument implements CommandLineArgumentProvider {

    /// Must be the same as in `ModuleBuildInfo` of `meshdi-moduleit-processor`.
    private static final String OPTION = "meshdi.module.build";

    /// Returns the file with the values of the build.
    ///
    /// @return the file that [ModuleBuildInfoTask] writes
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getBuildInfo();

    @Override
    public Iterable<String> asArguments() {
        return List.of("-A" + OPTION + "=" + getBuildInfo().get().getAsFile().getAbsolutePath());
    }

}
