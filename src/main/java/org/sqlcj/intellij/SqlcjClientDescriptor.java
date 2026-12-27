package org.sqlcj.intellij;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.platform.lsp.api.LspClientDescriptor;

import java.io.File;
import java.nio.file.Path;

/** The one server of a project: how it is started, and which files it gets. */
final class SqlcjClientDescriptor extends LspClientDescriptor {

    private static final String JAVA = SystemInfo.isWindows ? "java.exe" : "java";

    private final Path pluginDirectory;

    SqlcjClientDescriptor(Project project, Path pluginDirectory) {
        super(project, "sqlcj", roots(project));
        this.pluginDirectory = pluginDirectory;
    }

    /**
     * The project's directory alone. The IDE starts another server for other
     * roots, and the content roots change when a build is imported.
     */
    private static VirtualFile[] roots(Project project) {
        String path = project.getBasePath();
        VirtualFile directory = path == null ? null : LocalFileSystem.getInstance().findFileByPath(path);

        return directory == null ? VirtualFile.EMPTY_ARRAY : new VirtualFile[] { directory };
    }

    @Override
    public boolean isSupportedFile(VirtualFile file) {
        return SqlcjFiles.isSent(file);
    }

    @Override
    public GeneralCommandLine createCommandLine() throws ExecutionException {
        SqlcjSettings.State settings = SqlcjSettings.getInstance().getState();
        // Never the project's JDK, JAVA_HOME, or PATH: only the user and the IDE decide
        // what runs.
        String home = settings.javaHome.isEmpty() ? System.getProperty("java.home") : settings.javaHome;
        File java = new File(home, "bin/" + JAVA);

        if (!java.isAbsolute() || !java.isFile()) {
            throw new ExecutionException(
                "There is no Java in %s. Correct the JDK in Settings | Tools | sqlcj.".formatted(home)
            );
        }

        String jar = settings.serverJar.isEmpty()
            ? pluginDirectory.resolve("server/sqlcj-language-server.jar").toString()
            : settings.serverJar;

        return new GeneralCommandLine(java.getPath(), "-jar", jar)
            .withWorkingDirectory(pluginDirectory);
    }
}
