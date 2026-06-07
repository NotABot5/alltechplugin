import com.intellij.ui.JBColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.io.BufferedReader;
import java.io.File;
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
        public final long timestamp; // Add timestamp field

        VariableChange(String file, int line, int iteration, String valueBefore, String valueAfter, long timestamp) {
            this.file = file;
            this.line = line;
            this.iteration = iteration;
            this.valueBefore = valueBefore;
            this.valueAfter = valueAfter;
            this.timestamp = timestamp;
        }
    }

    private static final Pattern TIMESTAMP_P = Pattern.compile("\"timestamp\":(\\d+)");

    private static long longGroup(Pattern p, String s, long def) {
        Matcher m = p.matcher(s);
        return m.find() ? Long.parseLong(m.group(1)) : def;
    }

    private static String extractVariableValue(String json, String key) {
        Pattern pattern = Pattern.compile("\"" + key + "\":\"((?:\\\\.|[^\"\\\\])*)\"");
        Matcher matcher = pattern.matcher(json);
        if (matcher.find()) {
            return unescape(matcher.group(1));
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

        Map<String, String> lastValues = new HashMap<>();
        String previousFile = null;
        int previousLine = -1;

        try (BufferedReader reader = new BufferedReader(new FileReader(logFilePath))) {
            String raw;
            while ((raw = reader.readLine()) != null) {
                if (!raw.contains("\"event\":\"paused\"")) continue;

                String parsedFile = unescape(strGroup(FILE_P, raw));
                int parsedLine = intGroup(LINE_P, raw, -1);
                int iteration = intGroup(ITER_P, raw, 0);
                long timestamp = longGroup(TIMESTAMP_P, raw, 0);

                String locationKey = parsedFile + ":" + parsedLine + ":" + iteration;
                String variables = extractVariables(raw);

                if (variables.isEmpty()) {
                    // Update previous values even for empty variables
                    previousFile = parsedFile;
                    previousLine = parsedLine;
                    continue;
                }

                String[] entries = variables.split("\\},\\{");
                for (String entry : entries) {
                    String cleanEntry = entry.replace("{", "").replace("}", "");

                    String name = extractVariableValue(cleanEntry, "name");
                    if (!variableName.equals(name)) continue;

                    String currentValue = extractVariableValue(cleanEntry, "value");
                    String previousValue = lastValues.get(name);

                    if (previousValue != null && !previousValue.equals(currentValue)) {
                        // Use previous file and line instead of current ones
                        String changeFile = (previousFile != null) ? previousFile : parsedFile;
                        int changeLine = (previousLine != -1) ? previousLine : parsedLine;

                        changes.add(new VariableChange(changeFile, changeLine, iteration,
                                previousValue, currentValue, timestamp));
                    }

                    lastValues.put(name, currentValue);
                }

                // Update previous values after processing this entry
                previousFile = parsedFile;
                previousLine = parsedLine;
            }
        } catch (IOException e) {
            e.printStackTrace();
        }

        // Sort by filename first, then by timestamp
        changes.sort((a, b) -> {
            // First sort by filename (case-insensitive)
            String fileA = new File(a.file).getName();
            String fileB = new File(b.file).getName();
            int fileComparison = fileA.compareToIgnoreCase(fileB);

            if (fileComparison != 0) {
                return fileComparison;
            }

            // If filenames are the same, sort by timestamp
            return Long.compare(a.timestamp, b.timestamp);
        });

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
