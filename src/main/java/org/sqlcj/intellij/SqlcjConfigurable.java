package org.sqlcj.intellij;

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectManager;
import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.platform.lsp.api.LspClientManager;
import com.intellij.util.ui.FormBuilder;

import javax.swing.JComponent;
import javax.swing.JPanel;

/** The page Tools | sqlcj of the settings. */
public final class SqlcjConfigurable implements Configurable {

    private TextFieldWithBrowseButton javaHome;
    private TextFieldWithBrowseButton serverJar;

    @Override
    public String getDisplayName() {
        return "sqlcj";
    }

    @Override
    public JComponent createComponent() {
        javaHome = new TextFieldWithBrowseButton();
        javaHome.addBrowseFolderListener(null, FileChooserDescriptorFactory.singleDir());
        serverJar = new TextFieldWithBrowseButton();
        serverJar.addBrowseFolderListener(null, FileChooserDescriptorFactory.singleFile());

        return FormBuilder.createFormBuilder()
            .addLabeledComponent("JDK:", javaHome)
            .addTooltip("The home directory of a JDK 17 or later. When empty, the runtime of the IDE is used.")
            .addLabeledComponent("Server JAR:", serverJar)
            .addTooltip("A sqlcj language server to use instead of the one in the plugin.")
            .addComponentFillVertically(new JPanel(), 0)
            .getPanel();
    }

    @Override
    public boolean isModified() {
        SqlcjSettings.State state = SqlcjSettings.getInstance().getState();

        return !state.javaHome.equals(text(javaHome)) || !state.serverJar.equals(text(serverJar));
    }

    @Override
    public void reset() {
        SqlcjSettings.State state = SqlcjSettings.getInstance().getState();

        javaHome.setText(state.javaHome);
        serverJar.setText(state.serverJar);
    }

    @Override
    public void apply() {
        SqlcjSettings.State state = new SqlcjSettings.State();

        state.javaHome = text(javaHome);
        state.serverJar = text(serverJar);
        SqlcjSettings.getInstance().loadState(state);

        for (Project project : ProjectManager.getInstance().getOpenProjects()) {
            LspClientManager.getInstance(project).stopAndRestartClientsIfNeeded(SqlcjIntegrationProvider.class);
        }
    }

    @Override
    public void disposeUIResources() {
        javaHome = null;
        serverJar = null;
    }

    private static String text(TextFieldWithBrowseButton field) {
        return field.getText().trim();
    }
}
