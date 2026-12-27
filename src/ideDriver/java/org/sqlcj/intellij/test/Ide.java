package org.sqlcj.intellij.test;

import com.intellij.codeHighlighting.TextEditorHighlightingPassRegistrar;
import com.intellij.codeInsight.codeVision.CodeVisionEntry;
import com.intellij.codeInsight.codeVision.ui.model.CodeVisionListData;
import com.intellij.codeInsight.codeVision.ui.renderers.BlockCodeVisionInlayRenderer;
import com.intellij.codeInsight.daemon.impl.DaemonCodeAnalyzerEx;
import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.ide.impl.OpenProjectTask;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionUiKind;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.ex.ActionUtil;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.Inlay;
import com.intellij.openapi.editor.ex.util.EditorUtil;
import com.intellij.openapi.editor.impl.DocumentMarkupModel;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.TextEditor;
import com.intellij.openapi.module.Module;
import com.intellij.openapi.module.ModuleManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ex.ProjectManagerEx;
import com.intellij.openapi.roots.ModuleRootModificationUtil;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.platform.lsp.api.LspClient;
import com.intellij.platform.lsp.api.LspClientManager;
import com.intellij.platform.lsp.api.LspIntegrationProvider;
import org.sqlcj.intellij.SqlcjIntegrationProvider;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** What a user sees and does in one open project. */
final class Ide {

    private static final String LINK = "Go to SQL Query";

    /** A marked text and its line, counted from 0. */
    record Mark(int line, String text) {
    }

    final Project project;
    private final Path directory;

    private Ide(Project project, Path directory) {
        this.project = project;
        this.directory = directory;
    }

    static Ide open(Path directory) {
        Project project = ProjectManagerEx.getInstanceEx().openProject(directory, OpenProjectTask.build());

        check(project != null, "the project is open");
        // Without a visible editor, 2026.3 would never create it, and highlight
        // nothing.
        TextEditorHighlightingPassRegistrar.getInstance(project);

        return new Ide(project, directory);
    }

    /** Adds a Java module with the project's directory as its content root. */
    void addModule() {
        VirtualFile root = file(".");

        onEventThread(
            () -> WriteAction.compute(() -> {
                Module module = ModuleManager.getInstance(project)
                    .newModule(directory.resolve("imported.iml"), "JAVA_MODULE");

                ModuleRootModificationUtil.addContentRoot(module, root);

                return module;
            })
        );
    }

    VirtualFile file(String path) {
        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(directory.resolve(path));

        check(file != null, path + " exists");

        return file;
    }

    Editor openFile(String path) {
        VirtualFile file = file(path);

        return onEventThread(
            () -> Arrays.stream(FileEditorManager.getInstance(project).openFile(file, true))
                .filter(TextEditor.class::isInstance)
                .map(editor -> ((TextEditor) editor).getEditor())
                .findFirst()
                .orElseThrow()
        );
    }

    /** The editor in front. */
    Editor selected() {
        return onEventThread(() -> FileEditorManager.getInstance(project).getSelectedTextEditor());
    }

    void replace(Editor editor, String before, String after) {
        onEventThread(() -> {
            int start = offset(editor, before);

            WriteCommandAction.runWriteCommandAction(
                project,
                () -> editor.getDocument().replaceString(start, start + before.length(), after)
            );

            return null;
        });
        check(isUnsaved(editor), "the text is not saved");
    }

    boolean isUnsaved(Editor editor) {
        return FileDocumentManager.getInstance().isDocumentUnsaved(editor.getDocument());
    }

    /** The errors sqlcj marks. The Database plugin marks some of its own. */
    List<Mark> marks(Editor editor) {
        return ReadAction.computeBlocking(() -> {
            Document document = editor.getDocument();
            List<Mark> marks = new ArrayList<>();

            DaemonCodeAnalyzerEx.processHighlights(
                document,
                project,
                HighlightSeverity.ERROR,
                0,
                document.getTextLength(),
                error -> {
                    if (error.getDescription() != null && error.getDescription().startsWith("Invalid query")) {
                        TextRange range = TextRange.create(error.getHighlighter());

                        marks.add(
                            new Mark(document.getLineNumber(range.getStartOffset()), document.getText(range))
                        );
                    }

                    return true;
                }
            );

            return marks;
        });
    }

    /** Every error in the editor as IntelliJ IDEA describes it, for the message of a failure. */
    List<HighlightInfo> errors(Editor editor) {
        return ReadAction.computeBlocking(
            () -> Arrays.stream(DocumentMarkupModel.forDocument(editor.getDocument(), project, true).getAllHighlighters())
                .map(HighlightInfo::fromRangeHighlighter)
                .filter(info -> info != null && info.getSeverity() == HighlightSeverity.ERROR)
                .toList()
        );
    }

    /** Invokes Go To Declaration on a word that the text holds once. */
    void goToDeclaration(Editor editor, String word) {
        AnAction action = ActionManager.getInstance().getAction("GotoDeclaration");

        onEventThread(() -> {
            editor.getCaretModel().moveToOffset(offset(editor, word) + 1);

            AnActionEvent event = AnActionEvent.createEvent(
                action,
                EditorUtil.getEditorDataContext(editor),
                null,
                "test",
                ActionUiKind.NONE,
                null
            );

            return ActionUtil.performAction(action, event);
        });
    }

    /** The links that are displayed in the editor. */
    List<Inlay<?>> links(Editor editor) {
        return onEventThread(
            () -> editor.getInlayModel()
                .getBlockElementsInRange(0, editor.getDocument().getTextLength())
                .stream()
                .<Inlay<?>>map(inlay -> inlay)
                .filter(inlay -> link(inlay) != null)
                .toList()
        );
    }

    /** Clicks in the middle of a link with the mouse. */
    void click(Inlay<?> inlay) {
        onEventThread(() -> {
            BlockCodeVisionInlayRenderer renderer = (BlockCodeVisionInlayRenderer) inlay.getRenderer();
            Rectangle bounds = renderer.calculateCodeVisionEntryBounds(link(inlay));
            Point point = new Point((int) bounds.getCenterX(), (int) bounds.getCenterY());

            renderer.mouseMoved(event(inlay, MouseEvent.MOUSE_MOVED, point), point);
            renderer.mousePressed(event(inlay, MouseEvent.MOUSE_PRESSED, point), point);
            renderer.mouseReleased(event(inlay, MouseEvent.MOUSE_RELEASED, point), point);

            return null;
        });
    }

    private static MouseEvent event(Inlay<?> inlay, int id, Point point) {
        return new MouseEvent(
            inlay.getEditor().getContentComponent(),
            id,
            System.currentTimeMillis(),
            0,
            point.x,
            point.y,
            1,
            false,
            id == MouseEvent.MOUSE_MOVED ? MouseEvent.NOBUTTON : MouseEvent.BUTTON1
        );
    }

    private static CodeVisionEntry link(Inlay<?> inlay) {
        CodeVisionListData data = inlay.getUserData(CodeVisionListData.KEY);

        return data == null
            ? null
            : data.getVisibleLens()
                .stream()
                .filter(entry -> entry.getLongPresentation().equals(LINK))
                .findFirst()
                .orElse(null);
    }

    List<LspClient> clients() {
        return List.copyOf(LspClientManager.getInstance(project).getClients(SqlcjIntegrationProvider.class));
    }

    /** Whether the status bar shows an error for the only server. */
    boolean showsError(VirtualFile file) {
        LspIntegrationProvider provider = LspIntegrationProvider.Companion.getEP_NAME()
            .findExtensionOrFail(SqlcjIntegrationProvider.class);

        return clients().size() == 1
            && onEventThread(() -> provider.createWidgetItem(clients().get(0), file).isError());
    }

    /** Where a text starts that the document holds once. */
    static int offset(Editor editor, String text) {
        String all = editor.getDocument().getText();
        int offset = all.indexOf(text);

        check(offset >= 0 && offset == all.lastIndexOf(text), "the document holds once: " + text);

        return offset;
    }

    static <T> T onEventThread(Supplier<T> action) {
        List<T> result = new ArrayList<>();

        ApplicationManager.getApplication().invokeAndWait(() -> result.add(action.get()));

        return result.get(0);
    }

    static void check(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError("Not true: " + what);
        }
    }

    static void waitUntil(String what, BooleanSupplier condition) throws InterruptedException {
        waitUntil(what, condition, () -> "");
    }

    /** @param state what the failure tells beside the condition */
    static void waitUntil(String what, BooleanSupplier condition, Supplier<Object> state) throws InterruptedException {
        long end = System.nanoTime() + 45_000_000_000L;

        while (!condition.getAsBoolean()) {
            check(System.nanoTime() < end, "%s. Instead: %s".formatted(what, state.get()));
            Thread.sleep(50);
        }
    }
}
