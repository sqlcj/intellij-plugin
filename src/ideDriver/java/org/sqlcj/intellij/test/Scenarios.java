package org.sqlcj.intellij.test;

import com.intellij.ide.trustedProjects.TrustedProjects;
import com.intellij.openapi.application.PathManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.Inlay;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.platform.lsp.api.LspClientManager;
import com.intellij.platform.lsp.api.LspServerState;
import com.intellij.psi.PsiManager;
import com.intellij.util.ui.UIUtil;
import org.sqlcj.intellij.SqlcjConfigurable;
import org.sqlcj.intellij.SqlcjIntegrationProvider;
import org.sqlcj.intellij.test.Ide.Mark;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;

import static org.sqlcj.intellij.test.Ide.check;
import static org.sqlcj.intellij.test.Ide.offset;
import static org.sqlcj.intellij.test.Ide.onEventThread;
import static org.sqlcj.intellij.test.Ide.waitUntil;

/** What the plugin promises, each on a project that the test has prepared. */
final class Scenarios {

    private static final String QUERIES = "db/users.sql";
    private static final String QUERY = "FindUserByEmail";
    private static final String METHOD = "findUserByEmail(String email)";
    private static final String GENERATED = "target/generated-sources/sqlcj/com/example/app/db/";
    private static final String REPOSITORY = GENERATED + "repositories/UserRepository.java";

    /** Time for something that must not come. */
    private static final int PAUSE = 3_000;

    private Scenarios() {
    }

    /** The marks, and both ways between a query and its method. */
    static void outcomes(Path directory, boolean plainText) throws Exception {
        Ide ide = Ide.open(directory);
        Editor queries = ide.openFile(QUERIES);

        System.out.println("The queries are " + language(ide, queries));
        check(!plainText || language(ide, queries).equals("TEXT"), "the queries are plain text");

        ide.replace(queries, "WHERE email", "WHERE emial");
        waitForMarks(ide, queries, new Mark(3, "emial"));

        ide.replace(queries, "-- name", "\n\n-- name");
        waitForMarks(ide, queries, new Mark(5, "emial"));

        ide.replace(queries, "WHERE emial", "WHERE email");
        waitForMarks(ide, queries);

        assertLeadsToMethod(ide, queries);
        ide.replace(queries, "-- name", "-- Two lines\n-- more\n-- name");
        assertLeadsToMethod(ide, queries);

        ide.replace(
            queries,
            "WHERE email = :email;",
            "WHERE email = :email;\n\n-- name: FindUserByName :optional\nSELECT *\nFROM users\nWHERE = :name;\n"
        );
        waitForMarks(ide, queries, new Mark(12, "="));

        ide.replace(queries, "FROM users\nWHERE = :name;", "FROM usres;");
        waitForMarks(ide, queries, new Mark(9, "-- name: FindUserByName :optional"));
        assertLeadsToMethod(ide, queries);

        assertLinkLeadsToQuery(ide, queries);
    }

    private static void assertLeadsToMethod(Ide ide, Editor queries) throws InterruptedException {
        Editor repository = ide.openFile(REPOSITORY);

        onEventThread(() -> {
            repository.getCaretModel().moveToOffset(0);
            return null;
        });
        ide.openFile(QUERIES);
        ide.goToDeclaration(queries, QUERY);
        waitUntil(
            "the query leads to its method",
            () -> ide.selected() == repository
                && onEventThread(() -> repository.getCaretModel().getOffset()) == offset(repository, METHOD),
            () -> ide.selected() + " at " + onEventThread(() -> ide.selected().getCaretModel().getLogicalPosition())
        );
    }

    private static void assertLinkLeadsToQuery(Ide ide, Editor queries) throws Exception {
        Editor repository = ide.openFile(REPOSITORY);

        waitUntil("the method has a link", () -> !ide.links(repository).isEmpty());

        List<Inlay<?>> links = ide.links(repository);

        check(links.size() == 1, "there is one link");
        check(
            line(repository, links.get(0).getOffset()) == line(repository, offset(repository, METHOD)),
            "the link is above the method"
        );

        ide.click(links.get(0));
        waitUntil(
            "the link leads to the query",
            () -> ide.selected() == queries
                && QUERY.equals(onEventThread(() -> queries.getSelectionModel().getSelectedText()))
        );
        check(ide.isUnsaved(queries), "the queries are still not saved");

        // The link of the generated one has come, so a missing link is no early one.
        Editor handWritten = ide.openFile("src/main/java/com/example/app/repositories/OrderRepository.java");

        Thread.sleep(PAUSE);
        check(ide.links(handWritten).isEmpty(), "a repository written by hand has no link");
        check(!isSent(ide, handWritten), "the server does not get it");
    }

    /** Neither the server nor the configured Java starts, whatever asks for it. */
    static void untrusted(Path directory) throws Exception {
        TrustedProjects.setProjectTrusted(directory, false);

        Ide ide = Ide.open(directory);

        check(!TrustedProjects.isProjectTrusted(ide.project), "the project is not trusted");
        ide.openFile(QUERIES);
        ide.openFile(REPOSITORY);
        LspClientManager.getInstance(ide.project).startClientsIfNeeded(SqlcjIntegrationProvider.class);
        Thread.sleep(PAUSE);
        check(ide.clients().isEmpty(), "there is no server");
    }

    static void laterConfiguration(Path directory) throws Exception {
        Ide ide = Ide.open(directory);
        Editor queries = ide.openFile(QUERIES);

        ide.replace(queries, "WHERE email", "WHERE emial");
        Thread.sleep(PAUSE);
        check(ide.clients().isEmpty(), "there is no server without a configuration");

        Files.move(directory.resolve("later.yaml"), directory.resolve("sqlcj.yaml"));
        ide.file("sqlcj.yaml");
        waitForMarks(ide, queries, new Mark(3, "emial"));
    }

    /** The module comes after the first file is open, as a Maven import brings it. */
    static void laterModule(Path directory) throws Exception {
        Ide ide = Ide.open(directory);
        Editor queries = ide.openFile(QUERIES);

        ide.replace(queries, "WHERE email", "WHERE emial");
        // Longer than a first mark takes, which would stay beside the later one.
        Thread.sleep(10_000);
        check(ide.clients().isEmpty(), "there is no server before the module");

        ide.addModule();
        waitForMarks(ide, queries, new Mark(3, "emial"));
        // Another file, and time for a second server or mark.
        ide.openFile("db/schema.sql");
        ide.openFile(QUERIES);
        Thread.sleep(PAUSE);
        check(ide.clients().size() == 1, "there is one server");
        waitForMarks(ide, queries, new Mark(3, "emial"));

        ide.replace(queries, "WHERE emial", "WHERE email");
        waitForMarks(ide, queries);
    }

    static void brokenServer(Path directory) throws Exception {
        Ide ide = Ide.open(directory);
        Editor queries = ide.openFile(QUERIES);
        VirtualFile file = ide.file(QUERIES);

        waitUntil("the status bar shows an error", () -> ide.showsError(file), ide::clients);
        ide.replace(queries, "WHERE email", "WHERE emial");
        Thread.sleep(PAUSE);
        check(failedStarts() == 1, "the server was started once");
        check(ide.showsError(file), "the status bar still shows the error");

        clearServerJar();
        waitForMarks(ide, queries, new Mark(3, "emial"));
        check(ide.clients().get(0).getState() == LspServerState.Running && !ide.showsError(file), "the error is gone");
    }

    /** Does on the page of the settings what a user does. */
    private static void clearServerJar() {
        onEventThread(() -> {
            Configurable page = Configurable.APPLICATION_CONFIGURABLE.getExtensionList()
                .stream()
                .filter(extension -> SqlcjConfigurable.class.getName().equals(extension.instanceClass))
                .findFirst()
                .orElseThrow()
                .createConfigurable();
            List<TextFieldWithBrowseButton> fields = UIUtil.findComponentsOfType(
                page.createComponent(),
                TextFieldWithBrowseButton.class
            );

            page.reset();
            check(!page.isModified(), "the page is unchanged");
            check(fields.get(1).getText().endsWith("corrupt.jar"), "the page shows the JAR");
            fields.get(1).setText("");
            check(page.isModified(), "the page is changed");

            try {
                page.apply();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }

            check(!page.isModified(), "the page is applied");
            page.disposeUIResources();

            return null;
        });
    }

    /** How often the IDE's log says that Java refused the corrupt JAR. */
    private static int failedStarts() {
        try {
            String log = Files.readString(PathManager.getLogDir().resolve("idea.log"));

            return log.split("Invalid or corrupt jarfile", -1).length - 1;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Waits until exactly these errors are marked. */
    private static void waitForMarks(Ide ide, Editor editor, Mark... marks) throws InterruptedException {
        waitUntil(
            "the marks are " + List.of(marks),
            () -> ide.marks(editor).equals(List.of(marks)),
            () -> ide.marks(editor) + " in " + ide.errors(editor) + " at " + LocalTime.now()
        );
    }

    private static boolean isSent(Ide ide, Editor editor) {
        return ide.clients().get(0).getDescriptor().isSupportedFile(editor.getVirtualFile());
    }

    private static String language(Ide ide, Editor editor) {
        return ReadAction.computeBlocking(
            () -> PsiManager.getInstance(ide.project).findFile(editor.getVirtualFile()).getLanguage().getID()
        );
    }

    private static int line(Editor editor, int offset) {
        return editor.getDocument().getLineNumber(offset);
    }
}
