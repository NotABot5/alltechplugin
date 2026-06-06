import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

public class TimelineLogger {

    private static final String FILE_NAME = "timeline-log.json";
    private static String filePath = null;

    public static void initialize(String projectBasePath) {
        filePath = projectBasePath + File.separator + FILE_NAME;
        System.out.println("Timeline log will be written to: " + filePath);
    }

    public static String getFilePath() {
        return filePath;
    }



    public static void log(String data) {
        if (filePath == null) {
            System.err.println("TimelineLogger not initialized!");
            return;
        }
        
        try (FileWriter fw = new FileWriter(filePath, true)) {
            fw.write(data + "\n");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}