package org.sqlcj.intellij;

import com.intellij.openapi.vfs.VirtualFile;

import java.util.List;

/** Tells which files belong to sqlcj, by their names and places. */
final class SqlcjFiles {

    private static final List<String> CONFIGURATIONS = List.of("sqlcj.yaml", "sqlcj.yml");

    private SqlcjFiles() {
    }

    static boolean isConfiguration(String name) {
        return CONFIGURATIONS.contains(name);
    }

    /** Whether the server gets the file when it is open. */
    static boolean isSent(VirtualFile file) {
        return file.isInLocalFileSystem()
            && (isSqlOrConfiguration(file) || isGeneratedRepository(file));
    }

    /** Whether opening the file needs the server. */
    static boolean needsServer(VirtualFile file) {
        return isSent(file) && (isGeneratedRepository(file) || hasConfiguration(file));
    }

    private static boolean isSqlOrConfiguration(VirtualFile file) {
        return file.getName().endsWith(".sql") || isConfiguration(file.getName());
    }

    /**
     * Whether sqlcj generated the repository, which its manifest beside the
     * directory tells. It keeps a repository written by hand out.
     */
    private static boolean isGeneratedRepository(VirtualFile file) {
        VirtualFile directory = file.getParent();

        return file.getName().endsWith("Repository.java")
            && directory != null
            && directory.getName().equals("repositories")
            && directory.getParent() != null
            && directory.getParent().findChild("sqlcj-manifest.txt") != null;
    }

    private static boolean hasConfiguration(VirtualFile file) {
        for (VirtualFile directory = file.getParent(); directory != null; directory = directory.getParent()) {
            for (String name : CONFIGURATIONS) {
                if (directory.findChild(name) != null) {
                    return true;
                }
            }
        }

        return false;
    }
}
