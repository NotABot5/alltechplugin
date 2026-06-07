import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.util.messages.MessageBusConnection;
import com.intellij.xdebugger.*;
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import com.intellij.util.concurrency.AppExecutorUtil;

public class DebuggerTracker {

    private static final Map<String, Integer> iterationCounters = new HashMap<>();
    private static MessageBusConnection messageBusConnection = null;
    private static final List<XDebugSession> activeSessions = new ArrayList<>();

    public static void resetIterationCounters() {
        iterationCounters.clear();
        System.out.println("Iteration counters reset");
    }

    public static void attach(Project project, Runnable onSessionStopped, boolean isAuto) {
        detach();
        TimelineLogger.enableLogging();
        resetIterationCounters();

        messageBusConnection = project.getMessageBus().connect();
        messageBusConnection.subscribe(
                XDebuggerManager.TOPIC,
                new XDebuggerManagerListener() {
                    @Override
                    public void processStarted(@NotNull XDebugProcess debugProcess) {
                        XDebugSession session = debugProcess.getSession();
                        if(isAuto) {
                            attachToSession(session, onSessionStopped);
                        } else {
                            attachToSessionManual(session, onSessionStopped);
                        }
                    }
                }
        );

        XDebugSession currentSession = XDebuggerManager.getInstance(project).getCurrentSession();
        if (currentSession != null) {
            if(isAuto) {
                attachToSession(currentSession, onSessionStopped);
            } else {
                attachToSessionManual(currentSession, onSessionStopped);
            }
        }
    }

    public static void detach() {
        if (messageBusConnection != null) {
            messageBusConnection.disconnect();
            messageBusConnection = null;
        }
        activeSessions.clear();
        resetIterationCounters();
    }

    private static void autoResume(XDebugSession session) {
        ApplicationManager.getApplication().invokeLater(() -> {
            if (!session.isStopped() && session.isPaused()) {
                session.resume();
            }
        });
    }

    private static void attachToSession(XDebugSession session, Runnable onSessionStopped) {
        if (activeSessions.contains(session)) return;
        activeSessions.add(session);

        XDebugSessionListener listener = new XDebugSessionListener() {
            @Override
            public void sessionPaused() {
                String timestamp = String.valueOf(System.currentTimeMillis());
                captureVariables(session, timestamp, () -> autoResume(session));
            }

            @Override
            public void sessionResumed() {
                TimelineLogger.log("{\"event\":\"resumed\",\"timestamp\":" + System.currentTimeMillis() + "}");
            }

            @Override
            public void sessionStopped() {
                TimelineLogger.log("{\"event\":\"stopped\",\"timestamp\":" + System.currentTimeMillis() + "}");
                if (onSessionStopped != null) {
                    ApplicationManager.getApplication().invokeLater(onSessionStopped);
                }
                activeSessions.remove(session);
            }
        };

        session.addSessionListener(listener);
    }

    private static void attachToSessionManual(XDebugSession session, Runnable onSessionStopped) {
        if (activeSessions.contains(session)) return;
        activeSessions.add(session);

        XDebugSessionListener listener = new XDebugSessionListener() {
            @Override
            public void sessionPaused() {
                String timestamp = String.valueOf(System.currentTimeMillis());
                captureVariables(session, timestamp, () -> {
                    // In manual mode, don't auto-resume - let the user control execution
                });
            }

            @Override
            public void sessionResumed() {
                TimelineLogger.log("{\"event\":\"resumed\",\"timestamp\":" + System.currentTimeMillis() + "}");
            }

            @Override
            public void sessionStopped() {
                TimelineLogger.log("{\"event\":\"stopped\",\"timestamp\":" + System.currentTimeMillis() + "}");
                // In manual mode, don't call onSessionStopped - keep the tracker active
                // for subsequent debug sessions
                activeSessions.remove(session);
            }
        };

        session.addSessionListener(listener);
    }

    private static void captureVariables(XDebugSession session, String timestamp, Runnable onComplete) {
        XStackFrame frame = session.getCurrentStackFrame();
        if (frame == null) {
            TimelineLogger.log("{\"event\":\"paused\",\"timestamp\":" + timestamp
                    + ",\"file\":\"\",\"line\":-1,\"iteration\":0,\"variables\":[]}");
            onComplete.run();
            return;
        }

        String filePath = "";
        int line = -1;
        XSourcePosition position = frame.getSourcePosition();
        if (position != null) {
            filePath = position.getFile().getPath();
            line = position.getLine() + 1;
        }

        String locationKey = filePath + ":" + line;
        int iteration = iterationCounters.merge(locationKey, 1, Integer::sum);

        final String fileForLog = filePath;
        final int lineForLog = line;
        final int iterationForLog = iteration;

        // Use a Map to deduplicate variables by name
        Map<String, String> variableMap = Collections.synchronizedMap(new HashMap<>());

        AtomicBoolean completed = new AtomicBoolean(false);
        Runnable safeComplete = () -> {
            if (completed.compareAndSet(false, true)) {
                // Convert map to list for logging
                List<String> variableEntries = new ArrayList<>();
                synchronized (variableMap) {
                    variableEntries.addAll(variableMap.values());
                }
                logResults(timestamp, fileForLog, lineForLog, iterationForLog, variableEntries);
                onComplete.run();
            }
        };

        // Extended fallback to 2 seconds to allow proper object toString() calculations
        AppExecutorUtil.getAppScheduledExecutorService().schedule(
                safeComplete, 2000, TimeUnit.MILLISECONDS
        );

        frame.computeChildren(new XCompositeNode() {
            private final AtomicInteger pendingPresentations = new AtomicInteger(0);
            private volatile boolean isLastBatch = false;

            private void checkComplete() {
                if (isLastBatch && pendingPresentations.get() == 0) {
                    safeComplete.run();
                }
            }

            @Override
            public void addChildren(@NotNull XValueChildrenList children, boolean last) {
                int childCount = children.size();
                isLastBatch = last;

                if (childCount == 0) {
                    checkComplete();
                    return;
                }

                pendingPresentations.addAndGet(childCount);

                for (int i = 0; i < childCount; i++) {
                    final String varName = children.getName(i);
                    XValue value = children.getValue(i);
                    final String escapedName = escapeJson(varName);

                    value.computePresentation(new XValueNode() {
                        @Override
                        public void setPresentation(@Nullable Icon icon, @NotNull XValuePresentation presentation, boolean hasChildren) {
                            handlePresentation(presentation.getType(), renderPresentation(presentation));
                        }

                        @Override
                        public void setPresentation(@Nullable Icon icon, @NotNull String type, @NotNull String value, boolean hasChildren) {
                            handlePresentation(type, value);
                        }

                        private void handlePresentation(String originalType, String valStr) {
                            // ── 1.  Work out the type that will be written to JSON ────────────
                            String typeStr = (originalType == null || originalType.isEmpty())
                                    ? inferPrimitiveType(valStr)
                                    : originalType;

                            // ── 2.  Decide what extra processing (if any) is required ─────────
                            boolean lazyValue     = valStr.contains("Calculating") || valStr.contains("Collecting");
                            boolean listPlaceholder = looksLikeListPlaceholder(valStr);              // "size = N"
                            boolean arrayOrList     = isArrayOrListType(typeStr) || listPlaceholder;

                            XDebuggerEvaluator evaluator = frame.getEvaluator();
                            boolean canEvaluate = evaluator != null && isValidExpression(varName);

                            // ── 3.  Handle the three main scenarios ───────────────────────────
                            if (lazyValue && canEvaluate) {
                                // Force toString() so we get a real value instead of "Collecting…"
                                final String finalType = typeStr;
                                evaluator.evaluate("String.valueOf(" + varName + ")", new XDebuggerEvaluator.XEvaluationCallback() {
                                    @Override public void evaluated(@NotNull XValue x) {
                                        x.computePresentation(new XValueNode() {
                                            @Override public void setPresentation(@Nullable Icon i,@NotNull XValuePresentation p,boolean h){
                                                finishVariable(escapedName, finalType, renderPresentation(p)); }
                                            @Override public void setPresentation(@Nullable Icon i,@NotNull String t,@NotNull String v,boolean h){
                                                finishVariable(escapedName, finalType, v); }
                                            @Override public void setFullValueEvaluator(@NotNull XFullValueEvaluator e) {}
                                            @Override public boolean isObsolete() { return false; }
                                        }, XValuePlace.TREE);
                                    }
                                    @Override public void errorOccurred(@NotNull String msg) {
                                        finishVariable(escapedName, finalType, valStr);
                                    }
                                }, position);
                                return;
                            }

                            if (arrayOrList && canEvaluate) {
                                // Extract first few elements for arrays / java.util.List
                                String effectiveType = typeStr.isEmpty() ? "java.util.List" : typeStr;
                                extractArrayElements(evaluator, varName, effectiveType, valStr, position,
                                        enhanced -> finishVariable(escapedName, effectiveType, enhanced));
                                return;
                            }

                            // Fallback: log exactly what we already have
                            finishVariable(escapedName, typeStr, valStr);
                        }

                        private void finishVariable(String name, String tStr, String vStr) {
                            String finalType = tStr != null ? tStr : "";
                            String finalValue = vStr != null ? vStr : "";
                            String variableEntry = "{\"name\":\"" + name + "\",\"type\":\"" + escapeJson(finalType) + "\",\"value\":\"" + escapeJson(finalValue) + "\"}";

                            // Store in map to prevent duplicates (last one wins)
                            variableMap.put(name, variableEntry);

                            if (pendingPresentations.decrementAndGet() == 0) checkComplete();
                        }

                        @Override public void setFullValueEvaluator(@NotNull XFullValueEvaluator fullValueEvaluator) {}
                        @Override public boolean isObsolete() { return false; }
                    }, XValuePlace.TREE);
                }
            }

            @Override
            public void tooManyChildren(int remaining) {
                isLastBatch = true;
                checkComplete();
            }

            @Override public void setAlreadySorted(boolean alreadySorted) {}
            @Override public void setErrorMessage(@NotNull String errorMessage) { isLastBatch = true; checkComplete(); }
            @Override public void setErrorMessage(@NotNull String errorMessage, @Nullable XDebuggerTreeNodeHyperlink link) { isLastBatch = true; checkComplete(); }
            @Override public void setMessage(@NotNull String message, Icon icon, @NotNull SimpleTextAttributes attributes, XDebuggerTreeNodeHyperlink link) {}
            @Override public boolean isObsolete() { return false; }
        });
    }

    private static boolean looksLikeListPlaceholder(String value) {
        // Matches "size = 0", "size = 12",  "size = 3  (id=123)", etc.
        return value != null && value.trim().matches("size\\s*=\\s*\\d+.*");
    }

    private static boolean isArrayOrListType(String type) {
        if (type == null) return false;
        // Check for array types
        return type.contains("]@");
    }

    private static void extractArrayElements(XDebuggerEvaluator evaluator, String varName, String type,
                                             String originalValue, XSourcePosition position,
                                             Consumer<String> callback) {
        // Try to get length first
        String lengthExpression = varName + ".length";

        evaluator.evaluate(lengthExpression, new XDebuggerEvaluator.XEvaluationCallback() {
            @Override
            public void evaluated(@NotNull XValue lengthResult) {
                lengthResult.computePresentation(new XValueNode() {
                    @Override
                    public void setPresentation(@Nullable Icon icon, @NotNull XValuePresentation presentation, boolean hasChildren) {
                        handleLengthResult(renderPresentation(presentation));
                    }
                    @Override
                    public void setPresentation(@Nullable Icon icon, @NotNull String lengthType, @NotNull String lengthValue, boolean hasChildren) {
                        handleLengthResult(lengthValue);
                    }

                    private void handleLengthResult(String lengthStr) {
                        try {
                            int length = Integer.parseInt(lengthStr.trim());
                            if (length == 0) {
                                callback.accept("[]");
                                return;
                            }

                            int elementsToShow = Math.min(length, 8);
                            extractElements(evaluator, varName, type, length, elementsToShow, position, callback);

                        } catch (NumberFormatException e) {
                            // Failed to parse length, fall back to original value
                            callback.accept(originalValue);
                        }
                    }

                    @Override public void setFullValueEvaluator(@NotNull XFullValueEvaluator fullValueEvaluator) {}
                    @Override public boolean isObsolete() { return false; }
                }, XValuePlace.TREE);
            }

            @Override
            public void errorOccurred(@NotNull String errorMessage) {
                // Failed to get length, fall back to original value
                callback.accept(originalValue);
            }
        }, position);
    }

    private static void extractElements(XDebuggerEvaluator evaluator, String varName, String type,
                                        int totalLength, int elementsToShow, XSourcePosition position,
                                        Consumer<String> callback) {
        List<String> elements = new ArrayList<>();
        AtomicInteger pendingElements = new AtomicInteger(elementsToShow);

        for (int i = 0; i < elementsToShow; i++) {
            String elementExpression = varName + "[" + i + "]";

            final int index = i;
            evaluator.evaluate(elementExpression, new XDebuggerEvaluator.XEvaluationCallback() {
                @Override
                public void evaluated(@NotNull XValue elementResult) {
                    elementResult.computePresentation(new XValueNode() {
                        @Override
                        public void setPresentation(@Nullable Icon icon, @NotNull XValuePresentation presentation, boolean hasChildren) {
                            handleElementResult(index, renderPresentation(presentation));
                        }
                        @Override
                        public void setPresentation(@Nullable Icon icon, @NotNull String elementType, @NotNull String elementValue, boolean hasChildren) {
                            handleElementResult(index, elementValue);
                        }

                        private void handleElementResult(int idx, String value) {
                            synchronized (elements) {
                                // Ensure list is large enough
                                while (elements.size() <= idx) {
                                    elements.add("?");
                                }
                                elements.set(idx, value);
                            }

                            if (pendingElements.decrementAndGet() == 0) {
                                // All elements retrieved, format the result
                                StringBuilder result = new StringBuilder("[");
                                synchronized (elements) {
                                    for (int j = 0; j < elements.size(); j++) {
                                        if (j > 0) result.append(", ");
                                        result.append(elements.get(j));
                                    }
                                }
                                if (totalLength > elementsToShow) {
                                    result.append(", ... (").append(totalLength - elementsToShow).append(" more)");
                                }
                                result.append("]");
                                callback.accept(result.toString());
                            }
                        }

                        @Override public void setFullValueEvaluator(@NotNull XFullValueEvaluator fullValueEvaluator) {}
                        @Override public boolean isObsolete() { return false; }
                    }, XValuePlace.TREE);
                }

                @Override
                public void errorOccurred(@NotNull String errorMessage) {
                    synchronized (elements) {
                        while (elements.size() <= index) {
                            elements.add("?");
                        }
                        elements.set(index, "ERROR");
                    }

                    if (pendingElements.decrementAndGet() == 0) {
                        // Format partial result
                        StringBuilder result = new StringBuilder("[");
                        synchronized (elements) {
                            for (int j = 0; j < elements.size(); j++) {
                                if (j > 0) result.append(", ");
                                result.append(elements.get(j));
                            }
                        }
                        if (totalLength > elementsToShow) {
                            result.append(", ... (").append(totalLength - elementsToShow).append(" more)");
                        }
                        result.append("]");
                        callback.accept(result.toString());
                    }
                }
            }, position);
        }
    }

    private static String renderPresentation(XValuePresentation presentation) {
        final StringBuilder valueText = new StringBuilder();
        presentation.renderValue(new XValuePresentation.XValueTextRenderer() {
            @Override public void renderValue(@NotNull String v) { valueText.append(v); }
            @Override public void renderValue(@NotNull String v, @Nullable TextAttributesKey key) { valueText.append(v); }
            @Override public void renderStringValue(@NotNull String v) { valueText.append(v); }
            @Override public void renderStringValue(@NotNull String v, @Nullable String additional, int maxLength) { valueText.append(v); }
            @Override public void renderNumericValue(@NotNull String v) { valueText.append(v); }
            @Override public void renderKeywordValue(@NotNull String v) { valueText.append(v); }
            @Override public void renderError(@NotNull String error) { valueText.append("ERROR: ").append(error); }
            @Override public void renderSpecialSymbol(@NotNull String symbol) { valueText.append(symbol); }
            @Override public void renderComment(@NotNull String comment) { valueText.append(comment); }
        });
        return valueText.toString();
    }

    private static boolean isValidExpression(String name) {
        if (name == null || name.isEmpty()) return false;
        // Allows simple java identifiers like "i", "myVar", "this"
        // Skips complex memory addresses or brackets like "[0]" which would fail String.valueOf()
        return name.matches("[a-zA-Z_$][a-zA-Z0-9_$]*");
    }

    private static String inferPrimitiveType(String val) {
        if (val == null) return "";
        if (val.equals("true") || val.equals("false")) return "boolean";
        if (val.matches("-?\\d+")) return "int";
        if (val.matches("-?\\d+\\.\\d+")) return "double";
        if (val.startsWith("'") && val.endsWith("'")) return "char";
        return "";
    }

    private static void logResults(String timestamp, String file, int line, int iteration, List<String> variableEntries) {
        StringBuilder json = new StringBuilder();
        json.append("{\"event\":\"paused\",\"timestamp\":").append(timestamp)
                .append(",\"file\":\"").append(escapeJson(file)).append("\"")
                .append(",\"line\":").append(line)
                .append(",\"iteration\":").append(iteration)
                .append(",\"variables\":[");

        synchronized (variableEntries) {
            json.append(String.join(",", variableEntries));
        }

        json.append("]}");
        TimelineLogger.log(json.toString());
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