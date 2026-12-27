package org.sqlcj.intellij;

import com.intellij.openapi.extensions.PluginAware;
import com.intellij.openapi.extensions.PluginDescriptor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.util.IconLoader;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.platform.lsp.api.LspClient;
import com.intellij.platform.lsp.api.LspIntegrationProvider;
import com.intellij.platform.lsp.api.lsWidget.LspClientWidgetItem;

import javax.swing.Icon;
import java.nio.file.Path;

/** Starts the sqlcj language server for a project, which the IDE does only when it is trusted. */
public final class SqlcjIntegrationProvider implements LspIntegrationProvider, PluginAware {

    private static final Icon ICON = IconLoader.getIcon("/icons/sqlcj.svg", SqlcjIntegrationProvider.class);

    private Path pluginDirectory;

    @Override
    public void setPluginDescriptor(PluginDescriptor plugin) {
        pluginDirectory = plugin.getPluginPath();
    }

    @Override
    public void fileOpened(Project project, VirtualFile file, LspClientStarter starter) {
        // Marks that are made before a build is imported would stay beside the ones
        // made after it. The IDE asks again when the project gets its content.
        if (SqlcjFiles.needsServer(file) && ProjectFileIndex.getInstance(project).isInContent(file)) {
            starter.ensureClientStarted(new SqlcjClientDescriptor(project, pluginDirectory));
        }
    }

    @Override
    public LspClientWidgetItem createWidgetItem(LspClient client, VirtualFile currentFile) {
        return new LspClientWidgetItem(client, currentFile, ICON, SqlcjConfigurable.class);
    }
}
