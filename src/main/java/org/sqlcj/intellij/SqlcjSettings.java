package org.sqlcj.intellij;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.RoamingType;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.Storage;

/**
 * The settings, which belong to the application, so a project cannot decide
 * which program runs. They are paths of this machine, so they are not synced.
 */
@Service
@com.intellij.openapi.components.State(
    name = "Sqlcj",
    storages = @Storage(value = "sqlcj.xml", roamingType = RoamingType.DISABLED)
)
public final class SqlcjSettings implements PersistentStateComponent<SqlcjSettings.State> {

    private volatile State state = new State();

    /** An empty value stands for what the IDE and the plugin bring. */
    public static final class State {

        /** The home directory of the JDK that runs the server. */
        public String javaHome = "";
        /** The JAR of the server. */
        public String serverJar = "";
    }

    static SqlcjSettings getInstance() {
        return ApplicationManager.getApplication().getService(SqlcjSettings.class);
    }

    @Override
    public State getState() {
        return state;
    }

    @Override
    public void loadState(State state) {
        this.state = state;
    }
}
