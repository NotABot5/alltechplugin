import com.intellij.execution.RunManager;
import com.intellij.execution.RunnerAndConfigurationSettings;
import com.intellij.execution.executors.DefaultDebugExecutor;
import com.intellij.execution.runners.ExecutionUtil;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBPanel;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.JBUI;

import javax.swing.*;
import java.util.List;
import java.awt.*;

public class TimelineToolWindowContent {
    private final Project project;
    private final JPanel contentPanel;
    private final JBLabel statusLabel;
    private JBTextField diffTextField;
    private JButton automaticRunButton;
    private JButton keepBreakpointsButton;
    private JButton startManualButton;
    private JButton stopManualButton;
    private boolean isTracking = false;
    private boolean isManualLogging = false;
    private boolean shouldKeepBreakpoints = false;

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
        JBLabel titleLabel = new JBLabel("StateLens");
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 16f));
        mainPanel.add(titleLabel, gbc);

        // Status label
        gbc.gridy++;
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 12f));
        mainPanel.add(statusLabel, gbc);

        // Automatic Section
        gbc.gridy++;
        gbc.insets = JBUI.insets(15, 5, 5, 5); // Extra top margin for section spacing
        JBLabel automaticTitle = new JBLabel("Automatic");
        automaticTitle.setFont(automaticTitle.getFont().deriveFont(Font.BOLD, 14f));
        mainPanel.add(automaticTitle, gbc);

        // Automatic run button
        gbc.gridy++;
        gbc.insets = JBUI.insets(5);
        automaticRunButton = new JButton("Automatic run");
        automaticRunButton.addActionListener(e -> startTracking(false));
        mainPanel.add(automaticRunButton, gbc);

        // Keep breakpoints button
        gbc.gridy++;
        keepBreakpointsButton = new JButton("Run (keep breakpoints)");
        keepBreakpointsButton.addActionListener(e -> startTracking(true));
        mainPanel.add(keepBreakpointsButton, gbc);

        // Manual Section
        gbc.gridy++;
        gbc.insets = JBUI.insets(15, 5, 5, 5); // Extra top margin for section spacing
        JBLabel manualTitle = new JBLabel("Manual");
        manualTitle.setFont(manualTitle.getFont().deriveFont(Font.BOLD, 14f));
        mainPanel.add(manualTitle, gbc);

        // Start manual logging button
        gbc.gridy++;
        gbc.insets = JBUI.insets(5);
        startManualButton = new JButton("Start manual logging");
        startManualButton.addActionListener(e -> startManualLogging());
        mainPanel.add(startManualButton, gbc);

        // Stop manual logging button
        gbc.gridy++;
        stopManualButton = new JButton("Stop manual logging");
        stopManualButton.addActionListener(e -> stopManualLogging());
        stopManualButton.setEnabled(false);
        mainPanel.add(stopManualButton, gbc);

        // Manual Section
        gbc.gridy++;
        gbc.insets = JBUI.insets(15, 5, 5, 5); // Extra top margin for section spacing
        JBLabel manualTitle2 = new JBLabel("Logged data");
        manualTitle2.setFont(manualTitle2.getFont().deriveFont(Font.BOLD, 14f));
        mainPanel.add(manualTitle2, gbc);

        gbc.gridy++;
        gbc.insets = JBUI.insets(5);
        diffTextField = new JBTextField();
        diffTextField.setToolTipText("Enter variable name to search for changes");
        mainPanel.add(diffTextField, gbc);

        // Third button - search for variable changes
        gbc.gridy++;
        JButton findChangesButton = new JButton("Find Variable Changes");
        findChangesButton.addActionListener(e -> findVariableChanges());
        mainPanel.add(findChangesButton, gbc);

        // Clear log button
        gbc.gridy++;
        JButton clearLogButton = new JButton("Clear Log");
        clearLogButton.addActionListener(e -> clearLog());
        mainPanel.add(clearLogButton, gbc);

        // Add Enter key support for the text field
        diffTextField.addActionListener(e -> findVariableChanges());

        // Add to content panel
        contentPanel.add(mainPanel, BorderLayout.NORTH);
    }

    private void findVariableChanges() {
        String variableName = diffTextField.getText().trim();
        if (variableName.isEmpty()) {
            Messages.showWarningDialog(project,
                    "Please enter a variable name to search for.",
                    "Variable Name Required");
            return;
        }

        List<TimelineReader.VariableChange> changes =
                TimelineReader.findSpecificVariableChanges(TimelineLogger.getFilePath(), variableName);

        if (changes.isEmpty()) {
            Messages.showInfoMessage(project,
                    String.format("No changes found for variable '%s'.\n\nThis could mean:\n" +
                            "• The variable doesn't exist in the log\n" +
                            "• The variable never changed its value\n" +
                            "• The variable name is case-sensitive", variableName),
                    "No Changes Found");
        } else {
            new VariableChangesDialog(project, variableName, changes).show();
        }
    }

    private void startTracking(boolean keepBreakpoints) {
        if (isTracking) {
            return;
        }

        // Clear the log and reset counters when starting fresh tracking
        TimelineLogger.clear();
        DebuggerTracker.attach(project, this::stopTracking, true);
        this.shouldKeepBreakpoints = keepBreakpoints;

        // When the debug process finishes on its own, clean up automatically.
        DebuggerTracker.attach(project, this::stopTracking, true);

        // Set breakpoints on all .java files in the target folder
        String targetFolder = project.getBasePath();
        if(!keepBreakpoints) {
            BreakpointSetup.setBreakpointsInFolder(project, targetFolder);
        }

        // Actually launch the program under the debugger so it starts running
        if (!startDebugSession()) {
            BreakpointSetup.removeAllBreakpoints(project);
            return;
        }

        isTracking = true;
        updateButtonStates();
        statusLabel.setText("Timeline Watch: Active ✓");
        statusLabel.setForeground(new Color(76, 175, 80)); // Green
    }

    private void startManualLogging() {
        if (isManualLogging) {
            return;
        }

        TimelineLogger.enableLogging();
        DebuggerTracker.attach(project, this::stopManualLogging,false);

        isManualLogging = true;
        updateButtonStates();
        statusLabel.setText("Manual Logging: Active ✓");
        statusLabel.setForeground(new Color(76, 175, 80)); // Green
    }

    private void stopManualLogging() {
        if (!isManualLogging) {
            return;
        }

        isManualLogging = false;
        DebuggerTracker.detach();
        TimelineLogger.disableLogging();

        updateButtonStates();
        statusLabel.setText("Manual Logging: Inactive");
        statusLabel.setForeground(UIManager.getColor("Label.foreground"));
    }

    private void updateButtonStates() {
        boolean canStartAutomatic = !isTracking && !isManualLogging;
        boolean canStartManual = !isTracking && !isManualLogging;

        automaticRunButton.setEnabled(canStartAutomatic);
        keepBreakpointsButton.setEnabled(canStartAutomatic);
        startManualButton.setEnabled(canStartManual);
        stopManualButton.setEnabled(isManualLogging);

        if (isTracking) {
            automaticRunButton.setText("Running…");
            keepBreakpointsButton.setText("Running…");
        } else {
            automaticRunButton.setText("Automatic run");
            keepBreakpointsButton.setText("Run (keep breakpoints)");
        }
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
        if (!isTracking) {
            return;
        }
        isTracking = false;

        // Clean up breakpoints only if we shouldn't keep them
        if (!shouldKeepBreakpoints) {
            BreakpointSetup.removeAllBreakpoints(project);
        }

        DebuggerTracker.detach();
        TimelineLogger.disableLogging();

        updateButtonStates();
        statusLabel.setText("Timeline Watch: Inactive");
        statusLabel.setForeground(UIManager.getColor("Label.foreground"));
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