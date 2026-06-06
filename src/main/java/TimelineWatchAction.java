import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

public class TimelineWatchAction extends AnAction {
    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        // Get the current active project
        Project project = e.getProject();
        // Show a simple pop-up message
        Messages.showInfoMessage(project, "Timeline Watch Initialized!", "Hackathon Project");
    }
}