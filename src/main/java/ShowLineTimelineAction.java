import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * When invoked with the caret on a line, opens a window with all recorded iterations
 * for that line. Nested-loop iterations appear as expandable children.
 */
public class ShowLineTimelineAction extends AnAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        Editor editor = e.getData(CommonDataKeys.EDITOR);
        VirtualFile vFile = e.getData(CommonDataKeys.VIRTUAL_FILE);
        if (project == null || editor == null || vFile == null) return;

        int line = editor.getCaretModel().getLogicalPosition().line + 1; // 1-based
        String filePath = vFile.getPath();

        List<TimelineReader.Entry> entries =
                TimelineReader.readEntriesForLine(TimelineLogger.getFilePath(), filePath, line);

        if (entries.isEmpty()) {
            Messages.showInfoMessage(project,
                    "No recorded data for line " + line + ".",
                    "Line Timeline");
            return;
        }

        new TimelineDetailsDialog(project, line, entries).show();
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        boolean enabled = e.getData(CommonDataKeys.EDITOR) != null
                && e.getData(CommonDataKeys.VIRTUAL_FILE) != null;
        e.getPresentation().setEnabledAndVisible(enabled);
    }
}
