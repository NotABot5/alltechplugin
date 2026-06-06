import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

public class TimelineLogger {

    private static final String FILE_NAME = "timeline-log.json";
    private static String filePath = null;
    private static boolean loggingEnabled = true; // Start enabled by default

    public static void initialize(String projectBasePath) {
        if (projectBasePath == null) {
            System.err.println("Cannot initialize TimelineLogger with null project base path");
            return;
        }
        filePath = projectBasePath + File.separator + FILE_NAME;

        // Don't check file emptiness - let explicit enable/disable control logging
        System.out.println("Timeline log will be written to: " + filePath);
    }

    public static String getFilePath() {
        return filePath;
    }

    public static void log(String data) {
        if (filePath == null) {
            System.err.println("TimelineLogger not initialized! Cannot log data.");
            return;
        }

        // Only skip logging if explicitly disabled
        if (!loggingEnabled) {
            System.out.println("Logging disabled - skipping write");
            return;
        }

        try (FileWriter fw = new FileWriter(filePath, true)) {
            fw.write(data + "\n");
            fw.flush();
            System.out.println("Logged to file: " + data.substring(0, Math.min(50, data.length())) + "...");
        } catch (IOException e) {
            System.err.println("Failed to write to log file: " + filePath);
            e.printStackTrace();
        }
    }

    public static void clear() {
        if (filePath == null) {
            System.err.println("TimelineLogger not initialized!");
            return;
        }

        try (FileWriter fw = new FileWriter(filePath, false)) {
            fw.write("");
            fw.flush();
            System.out.println("Log file contents cleared: " + filePath);

            // Notify DebuggerTracker to clear its iteration counters
            DebuggerTracker.resetIterationCounters();
        } catch (IOException e) {
            System.err.println("Error clearing log file: " + filePath);
            e.printStackTrace();
        }
    }

    public static void enableLogging() {
        loggingEnabled = true;
        System.out.println("Logging enabled");
    }

    public static void disableLogging() {
        loggingEnabled = false;
        System.out.println("Logging disabled");
    }
}