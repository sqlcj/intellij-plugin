package org.sqlcj.intellij;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectManager;
import com.intellij.openapi.vfs.newvfs.BulkFileListener;
import com.intellij.openapi.vfs.newvfs.events.VFileCopyEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent;
import com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent;
import com.intellij.platform.lsp.api.LspClientManager;

import java.util.List;

/** Starts the server for the files that were open before their configuration appeared. */
final class ConfigurationListener implements BulkFileListener {

    @Override
    public void after(List<? extends VFileEvent> events) {
        if (events.stream().map(ConfigurationListener::newName).noneMatch(SqlcjFiles::isConfiguration)) {
            return;
        }

        for (Project project : ProjectManager.getInstance().getOpenProjects()) {
            LspClientManager.getInstance(project).startClientsIfNeeded(SqlcjIntegrationProvider.class);
        }
    }

    /** The name of a file that appeared, and an empty one for any other event. */
    private static String newName(VFileEvent event) {
        return switch (event) {
            case VFileCreateEvent create -> create.getChildName();
            case VFileCopyEvent copy -> copy.getNewChildName();
            case VFileMoveEvent move -> move.getFile().getName();
            case VFilePropertyChangeEvent change -> change.isRename() ? change.getNewValue().toString() : "";
            default -> "";
        };
    }
}
