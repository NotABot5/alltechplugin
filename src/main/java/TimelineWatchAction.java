import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

public class TimelineWatchAction extends AnAction {
    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;

        TimelineLogger.initialize("C:\\Users\\wojci\\OneDrive\\Pulpit\\alltechplugin");
        Messages.showInfoMessage(project, "Timeline Watch Started", "Hackathon");

        // TODO: attach debugger listener here
        DebuggerTracker.attach(project);
    }
}