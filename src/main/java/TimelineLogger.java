import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

public class TimelineLogger {

    private static final String FILE_NAME = "timeline-log.json";
    private static String filePath = null;

    public static void initialize(String projectBasePath) {
        if (projectBasePath == null) {
            System.err.println("Cannot initialize TimelineLogger with null project base path");
            return;
        }
        filePath = projectBasePath + File.separator + FILE_NAME;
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

        try (FileWriter fw = new FileWriter(filePath, true)) {
            fw.write(data + "\n");
            fw.flush(); // Ensure data is written immediately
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
            // Opening with append=false and writing nothing empties the file
            fw.write("");
            fw.flush();
            System.out.println("Log file contents cleared: " + filePath);
        } catch (IOException e) {
            System.err.println("Error clearing log file: " + filePath);
            e.printStackTrace();
        }
    }
}