import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileVisitor;
import com.intellij.xdebugger.XDebuggerManager;
import com.intellij.xdebugger.XDebuggerUtil;
import com.intellij.xdebugger.breakpoints.XBreakpointManager;
import com.intellij.xdebugger.breakpoints.XBreakpointProperties;
import com.intellij.xdebugger.breakpoints.XLineBreakpointType;

public class BreakpointSetup {

    /**
     * Sets line breakpoints on every executable line of every .java file
     * inside the given folder (searched recursively).
     */
    public static void setBreakpointsInFolder(Project project, String folderPath) {
        VirtualFile folder = LocalFileSystem.getInstance().findFileByPath(folderPath);
        if (folder == null || !folder.isDirectory()) {
            System.err.println("Breakpoint folder not found or not a directory: " + folderPath);
            return;
        }

        VfsUtilCore.visitChildrenRecursively(folder, new VirtualFileVisitor<Void>() {
            @Override
            public boolean visitFile(@org.jetbrains.annotations.NotNull VirtualFile file) {
                if (!file.isDirectory() && "java".equalsIgnoreCase(file.getExtension())) {
                    setBreakpointsOnFile(project, file);
                }
                return true;
            }
        });
    }

    private static void setBreakpointsOnFile(Project project, VirtualFile file) {
        Document document = ReadAction.compute(() ->
                FileDocumentManager.getInstance().getDocument(file));
        if (document == null) return;

        int lineCount = document.getLineCount();

        XBreakpointManager breakpointManager =
                XDebuggerManager.getInstance(project).getBreakpointManager();
        XLineBreakpointType<?>[] types =
                XDebuggerUtil.getInstance().getLineBreakpointTypes();

        WriteAction.run(() -> {
            for (int line = 0; line < lineCount; line++) {
                for (XLineBreakpointType<?> type : types) {
                    // canPutAt is true only for valid, executable lines
                    if (type.canPutAt(file, line, project)) {
                        addBreakpoint(breakpointManager, type, file, line);
                        break; // one breakpoint per line is enough
                    }
                }
            }
        });

        System.out.println("Set breakpoints on file: " + file.getPath());
    }

    private static <P extends XBreakpointProperties>
    void addBreakpoint(XBreakpointManager manager,
                       XLineBreakpointType<P> type,
                       VirtualFile file,
                       int line) {
        P properties = type.createBreakpointProperties(file, line);
        manager.addLineBreakpoint(type, file.getUrl(), line, properties);
    }

    public static void removeAllBreakpoints(Project project) {
        XBreakpointManager manager =
                XDebuggerManager.getInstance(project).getBreakpointManager();

        WriteAction.run(() -> {
            for (var breakpoint : manager.getAllBreakpoints()) {
                manager.removeBreakpoint(breakpoint);
            }
        });

        System.out.println("Removed all breakpoints");
    }
}