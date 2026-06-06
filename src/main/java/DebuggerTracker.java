import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.xdebugger.*;
import com.intellij.xdebugger.frame.*;
import com.intellij.xdebugger.frame.presentation.XValuePresentation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;
import com.intellij.execution.ExecutionException;
import com.intellij.execution.RunManager;
import com.intellij.execution.RunnerAndConfigurationSettings;
import com.intellij.execution.executors.DefaultDebugExecutor;
import com.intellij.execution.runners.ExecutionUtil;
import com.intellij.openapi.ui.Messages;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBPanel;
import com.intellij.util.ui.JBUI;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.util.concurrency.AppExecutorUtil;
import java.util.concurrent.TimeUnit;

public class DebuggerTracker {

    // Counts how many times each "file:line" location has been hit (loop iterations)
    private static final Map<String, Integer> iterationCounters = new HashMap<>();

    public static void attach(Project project, Runnable onSessionStopped) {
        project.getMessageBus().connect().subscribe(
                XDebuggerManager.TOPIC,
                new XDebuggerManagerListener() {
                    @Override
                    public void processStarted(@NotNull XDebugProcess debugProcess) {
                        XDebugSession session = debugProcess.getSession();
                        attachToSession(session, onSessionStopped);
                    }
                }
        );

        XDebugSession currentSession = XDebuggerManager.getInstance(project).getCurrentSession();
        if (currentSession != null) {
            attachToSession(currentSession, onSessionStopped);
            System.out.println("Attached to current debug session");
        } else {
            System.out.println("No current session, waiting for debug to start...");
        }
    }


    private static void autoResume(XDebugSession session) {
        // resume() touches the debugger model, which is EDT-only.
        // Schedule it on the EDT after a tiny delay so variable
        // capture has a chance to start first.
        AppExecutorUtil.getAppScheduledExecutorService().schedule(
                () -> ApplicationManager.getApplication().invokeLater(() -> {
                    if (!session.isStopped()) {
                        session.resume();
                    }
                }),
                50, TimeUnit.MILLISECONDS
        );
    }

    private static void attachToSession(XDebugSession session, Runnable onSessionStopped) {
        // Reset counters for a fresh run
        iterationCounters.clear();
        session.addSessionListener(new XDebugSessionListener() {
            @Override
            public void sessionPaused() {
                String timestamp = String.valueOf(System.currentTimeMillis());
                captureVariables(session, timestamp);
                autoResume(session);
            }

            @Override
            public void sessionResumed() {
                String timestamp = String.valueOf(System.currentTimeMillis());
                TimelineLogger.log("{\"event\":\"resumed\",\"timestamp\":" + timestamp + "}");
            }

            @Override
            public void sessionStopped() {
                String timestamp = String.valueOf(System.currentTimeMillis());
                TimelineLogger.log("{\"event\":\"stopped\",\"timestamp\":" + timestamp + "}");
                // Program finished executing: trigger automatic cleanup on the EDT
                if (onSessionStopped != null) {
                    ApplicationManager.getApplication().invokeLater(onSessionStopped);
                }
            }
        });
    }

    private static void captureVariables(XDebugSession session, String timestamp) {
        XStackFrame frame = session.getCurrentStackFrame();
        if (frame == null) {
            TimelineLogger.log("{\"event\":\"paused\",\"timestamp\":" + timestamp
                    + ",\"file\":\"\",\"line\":-1,\"iteration\":0,\"variables\":[]}");
            System.out.println("No stack frame available");
            return;
        }

        // Resolve current source location (file + line)
        String filePath = "";
        int line = -1;
        XSourcePosition position = frame.getSourcePosition();
        if (position != null) {
            filePath = position.getFile().getPath();
            line = position.getLine() + 1; // XSourcePosition is 0-based, make it human 1-based
        }

        // Compute iteration index for this exact location
        String locationKey = filePath + ":" + line;
        int iteration = iterationCounters.merge(locationKey, 1, Integer::sum);

        final String fileForLog = filePath;
        final int lineForLog = line;
        final int iterationForLog = iteration;

        List<String> variableEntries = Collections.synchronizedList(new ArrayList<>());

        frame.computeChildren(new XCompositeNode() {
            @Override
            public void addChildren(@NotNull XValueChildrenList children, boolean last) {
                int childCount = children.size();
                System.out.println("Found " + childCount + " variables");

                if (childCount == 0) {
                    logResults(timestamp, fileForLog, lineForLog, iterationForLog, variableEntries);
                    return;
                }

                AtomicInteger remaining = new AtomicInteger(childCount);

                for (int i = 0; i < childCount; i++) {
                    String name = children.getName(i);
                    XValue value = children.getValue(i);

                    String escapedName = escapeJson(name);

                    value.computePresentation(new XValueNode() {
                        @Override
                        public void setPresentation(@Nullable Icon icon,
                                                    @NotNull XValuePresentation presentation,
                                                    boolean hasChildren) {
                            final StringBuilder valueText = new StringBuilder();
                            presentation.renderValue(new XValuePresentation.XValueTextRenderer() {
                                @Override
                                public void renderValue(@NotNull String value) {
                                    valueText.append(value);
                                }

                                @Override
                                public void renderValue(@NotNull String value, @Nullable TextAttributesKey key) {
                                    valueText.append(value);
                                }

                                @Override
                                public void renderStringValue(@NotNull String value) {
                                    valueText.append(value);
                                }

                                @Override
                                public void renderStringValue(@NotNull String value, @Nullable String additionalSpecialCharsToHighlight, int maxLength) {
                                    valueText.append(value);
                                }

                                @Override
                                public void renderNumericValue(@NotNull String value) {
                                    valueText.append(value);
                                }

                                @Override
                                public void renderKeywordValue(@NotNull String value) {
                                    valueText.append(value);
                                }

                                @Override
                                public void renderError(@NotNull String error) {
                                    valueText.append("ERROR: ").append(error);
                                }

                                @Override
                                public void renderSpecialSymbol(@NotNull String symbol) {
                                    valueText.append(symbol);
                                }

                                @Override
                                public void renderComment(@NotNull String comment) {
                                    valueText.append(comment);
                                }
                            });

                            String valueStr = escapeJson(valueText.toString());
                            String typeStr = escapeJson(presentation.getType());

                            variableEntries.add("{\"name\":\"" + escapedName +
                                    "\",\"type\":\"" + typeStr +
                                    "\",\"value\":\"" + valueStr + "\"}");

                            if (remaining.decrementAndGet() == 0) {
                                logResults(timestamp, fileForLog, lineForLog, iterationForLog, variableEntries);
                            }
                        }

                        @Override
                        public void setPresentation(@Nullable Icon icon,
                                                    @NotNull String type,
                                                    @NotNull String value,
                                                    boolean hasChildren) {
                            String valueStr = escapeJson(value);
                            String typeStr = escapeJson(type);
                            variableEntries.add("{\"name\":\"" + escapedName +
                                    "\",\"type\":\"" + typeStr +
                                    "\",\"value\":\"" + valueStr + "\"}");

                            if (remaining.decrementAndGet() == 0) {
                                logResults(timestamp, fileForLog, lineForLog, iterationForLog, variableEntries);
                            }
                        }

                        @Override
                        public void setFullValueEvaluator(@NotNull XFullValueEvaluator fullValueEvaluator) {}

                        @Override
                        public boolean isObsolete() {
                            return false;
                        }
                    }, XValuePlace.TREE);
                }
            }

            @Override
            public void tooManyChildren(int remaining) {
                System.out.println("Too many children: " + remaining);
                logResults(timestamp, fileForLog, lineForLog, iterationForLog, variableEntries);
            }

            @Override
            public void setAlreadySorted(boolean alreadySorted) {}

            @Override
            public void setErrorMessage(@NotNull String errorMessage) {
                System.err.println("Error getting variables: " + errorMessage);
                logResults(timestamp, fileForLog, lineForLog, iterationForLog, variableEntries);
            }

            @Override
            public void setErrorMessage(@NotNull String errorMessage, @Nullable XDebuggerTreeNodeHyperlink link) {
                System.err.println("Error getting variables: " + errorMessage);
                logResults(timestamp, fileForLog, lineForLog, iterationForLog, variableEntries);
            }

            @Override
            public void setMessage(@NotNull String message, Icon icon, @NotNull SimpleTextAttributes attributes, XDebuggerTreeNodeHyperlink link) {
                System.out.println("Message: " + message);
            }

            @Override
            public boolean isObsolete() {
                return false;
            }
        });
    }

    private static void logResults(String timestamp, String file, int line, int iteration, List<String> variableEntries) {
        StringBuilder json = new StringBuilder();
        json.append("{\"event\":\"paused\",\"timestamp\":").append(timestamp)
                .append(",\"file\":\"").append(escapeJson(file)).append("\"")
                .append(",\"line\":").append(line)
                .append(",\"iteration\":").append(iteration)
                .append(",\"variables\":[");
        json.append(String.join(",", variableEntries));
        json.append("]}");

        TimelineLogger.log(json.toString());
        System.out.println("Logged " + variableEntries.size() + " variables at " + file + ":" + line
                + " (iteration " + iteration + ")");
    }

    private static String escapeJson(String str) {
        if (str == null) return "";
        return str.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
