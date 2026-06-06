import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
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
