import com.intellij.execution.RunManager;
import com.intellij.execution.RunnerAndConfigurationSettings;
import com.intellij.execution.executors.DefaultDebugExecutor;
import com.intellij.execution.runners.ExecutionUtil;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBPanel;
import com.intellij.util.ui.JBUI;

import javax.swing.*;
import java.awt.*;

public class TimelineToolWindowContent {
    private final Project project;
    private final JPanel contentPanel;
    private final JBLabel statusLabel;
    private boolean isTracking = false;

    public TimelineToolWindowContent(Project project) {
        this.project = project;
        this.contentPanel = new JBPanel<>(new BorderLayout());
        this.statusLabel = new JBLabel("Timeline Watch: Inactive");

        initializeUI();
    }

    private void initializeUI() {
        // Main panel with padding
        JPanel mainPanel = new JBPanel<>(new GridBagLayout());
        mainPanel.setBorder(JBUI.Borders.empty(10));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = JBUI.insets(5);

        // Title
        JBLabel titleLabel = new JBLabel("Timeline Debugger Tracker");
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 16f));
        mainPanel.add(titleLabel, gbc);

        // Status label
        gbc.gridy++;
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 12f));
        mainPanel.add(statusLabel, gbc);

        // Start button
        gbc.gridy++;
        JButton startButton = new JButton("Start Timeline Watch");
        startButton.addActionListener(e -> startTracking());
        mainPanel.add(startButton, gbc);

        // Stop button
        gbc.gridy++;
        JButton stopButton = new JButton("Stop Timeline Watch");
        stopButton.addActionListener(e -> stopTracking());
        stopButton.setEnabled(false);
        mainPanel.add(stopButton, gbc);

        // Open log file button
        gbc.gridy++;
        JButton openLogButton = new JButton("Open Log File");
        openLogButton.addActionListener(e -> openLogFile());
        mainPanel.add(openLogButton, gbc);

        // Clear log button
        gbc.gridy++;
        JButton clearLogButton = new JButton("Clear Log");
        clearLogButton.addActionListener(e -> clearLog());
        mainPanel.add(clearLogButton, gbc);

        // Enable/disable buttons based on tracking state
        startButton.addActionListener(e -> {
            startButton.setEnabled(false);
            stopButton.setEnabled(true);
        });

        stopButton.addActionListener(e -> {
            startButton.setEnabled(true);
            stopButton.setEnabled(false);
        });

        // Add to content panel
        contentPanel.add(mainPanel, BorderLayout.NORTH);
    }

    private void startTracking() {
        if (isTracking) {
            return;
        }

        // Clear the log and reset counters when starting fresh tracking
        TimelineLogger.clear();
        DebuggerTracker.attach(project);

        // Set breakpoints on all .java files in the target folder
        String targetFolder = project.getBasePath() + "/src";
        BreakpointSetup.setBreakpointsInFolder(project, targetFolder);

        // Actually launch the program under the debugger so it starts running
        if (!startDebugSession()) {
            return;
        }

        isTracking = true;
        statusLabel.setText("Timeline Watch: Active ✓");
        statusLabel.setForeground(new Color(76, 175, 80)); // Green

        Messages.showInfoMessage(project,
                "Timeline tracking started!\nVariables will be logged to timeline-log.json",
                "Timeline Watch Started");
    }


    private boolean startDebugSession() {
        RunManager runManager = RunManager.getInstance(project);
        RunnerAndConfigurationSettings settings = runManager.getSelectedConfiguration();

        if (settings == null) {
            settings = runManager.getAllSettings().stream()
                    .filter(s -> !s.isTemplate())
                    .findFirst()
                    .orElse(null);
            if (settings != null) {
                runManager.setSelectedConfiguration(settings);
            }
        }

        if (settings == null) {
            Messages.showErrorDialog(project,
                    "No runnable configuration found. Please create one first.",
                    "Cannot Start Timeline Watch");
            return false;
        }

        try {
            ExecutionUtil.runConfiguration(
                    settings,
                    DefaultDebugExecutor.getDebugExecutorInstance());
            return true;
        } catch (Exception ex) {
            Messages.showErrorDialog(project,
                    "Failed to start debug session: " + ex.getMessage(),
                    "Cannot Start Timeline Watch");
            return false;
        }
    }

    private void stopTracking() {
        isTracking = false;

        // Clean up all breakpoints we added
        BreakpointSetup.removeAllBreakpoints(project);

        DebuggerTracker.detach();
        TimelineLogger.disableLogging();

        statusLabel.setText("Timeline Watch: Inactive");
        statusLabel.setForeground(UIManager.getColor("Label.foreground"));

        Messages.showInfoMessage(project,
                "Timeline tracking stopped.",
                "Timeline Watch Stopped");
    }

    private void openLogFile() {
        String logPath = project.getBasePath() + "/timeline-log.json";
        Messages.showInfoMessage(project,
                "Log file location:\n" + logPath,
                "Timeline Log Location");

        // You could also add code here to open the file in the editor
        // FileEditorManager.getInstance(project).openFile(...)
    }

    private void clearLog() {
        int result = Messages.showYesNoDialog(project,
                "Are you sure you want to clear the timeline log?",
                "Clear Log",
                Messages.getQuestionIcon());

        if (result == Messages.YES) {
            TimelineLogger.clear();
            Messages.showInfoMessage(project, "Log file cleared!", "Success");
        }
    }

    public JPanel getContentPanel() {
        return contentPanel;
    }
}