import com.intellij.ui.JBColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads timeline-log.json (one JSON object per line) and extracts "paused" entries.
 * A lightweight parser is used to avoid extra dependencies.
 */
public class TimelineReader {

    public static class Entry {
        public final String file;
        public final int line;
        public final int iteration;
        public final String variablesRaw; // content between [ ... ] for display

        Entry(String file, int line, int iteration, String variablesRaw) {
            this.file = file;
            this.line = line;
            this.iteration = iteration;
            this.variablesRaw = variablesRaw;
        }
    }

    private static final Pattern LINE_P = Pattern.compile("\"line\":(-?\\d+)");
    private static final Pattern ITER_P = Pattern.compile("\"iteration\":(-?\\d+)");
    private static final Pattern FILE_P = Pattern.compile("\"file\":\"((?:\\\\.|[^\"\\\\])*)\"");

    /**
     * Returns all "paused" entries recorded for the given line of the given file,
     * ordered by iteration.
     */
    @NotNull
    public static List<Entry> readEntriesForLine(@Nullable String logFilePath,
                                                 @NotNull String filePath,
                                                 int line) {
        List<Entry> result = new ArrayList<>();
        if (logFilePath == null) return result;

        try (BufferedReader reader = new BufferedReader(new FileReader(logFilePath))) {
            String raw;
            while ((raw = reader.readLine()) != null) {
                if (!raw.contains("\"event\":\"paused\"")) continue;

                int parsedLine = intGroup(LINE_P, raw, -1);
                if (parsedLine != line) continue;

                String parsedFile = unescape(strGroup(FILE_P, raw));
                if (!sameFile(parsedFile, filePath)) continue;

                int iter = intGroup(ITER_P, raw, 0);
                String vars = extractVariables(raw);

                result.add(new Entry(parsedFile, parsedLine, iter, vars));
            }
        } catch (IOException e) {
            e.printStackTrace();
        }

        result.sort((a, b) -> Integer.compare(a.iteration, b.iteration));
        return result;
    }


    private static boolean sameFile(String a, String b) {
        if (a == null || b == null) return false;
        String na = a.replace('\\', '/');
        String nb = b.replace('\\', '/');
        return na.equalsIgnoreCase(nb) || na.endsWith(nb) || nb.endsWith(na);
    }
    public static class VariableChange {
        public final String file;
        public final int line;
        public final int iteration;
        public final String valueBefore;
        public final String valueAfter;

        VariableChange(String file, int line, int iteration, String valueBefore, String valueAfter) {
            this.file = file;
            this.line = line;
            this.iteration = iteration;
            this.valueBefore = valueBefore;
            this.valueAfter = valueAfter;
        }
    }

    private static String extractVariableValue(String variablesRaw, String variableName) {
        if (variablesRaw == null || variablesRaw.trim().isEmpty()) {
            return null;
        }

        String[] entries = variablesRaw.split("\\},\\{");
        for (String entry : entries) {
            String cleanEntry = entry.replace("{", "").replace("}", "");

            String name = extractValue(cleanEntry, "name");
            if (variableName.equals(name)) {
                return extractValue(cleanEntry, "value");
            }
        }
        return null;
    }

    private static String extractValue(String json, String key) {
        Pattern pattern = Pattern.compile("\"" + key + "\":\"((?:\\\\.|[^\"\\\\])*)\"");
        Matcher matcher = pattern.matcher(json);
        if (matcher.find()) {
            return unescapeJson(matcher.group(1));
        }
        return null;
    }

    private static String unescapeJson(String str) {
        if (str == null) return "";
        return str.replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t");
    }

    @NotNull
    public static List<VariableChange> findSpecificVariableChanges(@Nullable String logFilePath, @NotNull String variableName) {
        List<VariableChange> changes = new ArrayList<>();
        if (logFilePath == null) return changes;

        String previousValue = null;
        String previousFile = null;
        int previousLine = -1;

        try (BufferedReader reader = new BufferedReader(new FileReader(logFilePath))) {
            String raw;
            while ((raw = reader.readLine()) != null) {
                if (!raw.contains("\"event\":\"paused\"")) continue;

                int line = intGroup(LINE_P, raw, -1);
                if (line == -1) continue;

                String file = unescape(strGroup(FILE_P, raw));
                int iteration = intGroup(ITER_P, raw, 0);
                String vars = extractVariables(raw);

                String currentValue = extractVariableValue(vars, variableName);
                if (currentValue == null) continue; // Variable not found in this entry

                // Check if this variable changed from the previous occurrence
                if (previousValue != null && !previousValue.equals(currentValue)) {
                    if (!(!currentValue.equals("") && !currentValue.contains("Collecting data") && !currentValue.contains("size ="))) {}
                    else if (!(!currentValue.contains("Collecting data") && !currentValue.contains("size ="))) {}
                    else if (!(!previousValue.equals("") && !previousValue.contains("Collecting data") && !previousValue.contains("size ="))) {}
                    else if (!(!previousValue.contains("Collecting data") && !previousValue.contains("size ="))) {}
                    else changes.add(new VariableChange(file, line, iteration, previousValue, currentValue));
                }

                // Update tracking for this variable
                previousValue = currentValue;
                previousFile = file;
                previousLine = line;
            }
        } catch (IOException e) {
            e.printStackTrace();
        }

        return changes;
    }

    private static String extractVariables(String raw) {
        int start = raw.indexOf("\"variables\":[");
        if (start < 0) return "";
        start += "\"variables\":[".length();
        int end = raw.lastIndexOf(']');
        if (end < start) return "";
        return raw.substring(start, end);
    }

    private static int intGroup(Pattern p, String s, int def) {
        Matcher m = p.matcher(s);
        return m.find() ? Integer.parseInt(m.group(1)) : def;
    }

    private static String strGroup(Pattern p, String s) {
        Matcher m = p.matcher(s);
        return m.find() ? m.group(1) : "";
    }

    private static String unescape(String s) {
        if (s == null) return "";
        return s.replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t");
    }
}
