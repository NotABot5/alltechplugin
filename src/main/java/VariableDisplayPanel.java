import com.intellij.openapi.editor.colors.EditorColorsManager;
import com.intellij.openapi.editor.colors.EditorColorsScheme;
import com.intellij.openapi.editor.markup.TextAttributes;
import com.intellij.openapi.project.Project;
import com.intellij.ui.JBColor;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBPanel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import java.awt.*;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class VariableDisplayPanel extends JBPanel<VariableDisplayPanel> {
    private final Project project;
    private final JPanel contentPanel;
    private final JBScrollPane scrollPane;
    private final JTextPane textPane;

    public VariableDisplayPanel(@Nullable Project project) {
        super(new BorderLayout());
        this.project = project;

        contentPanel = new JBPanel<>(new BorderLayout());
        contentPanel.setBorder(JBUI.Borders.empty(15));

        // Create text pane for styled text
        textPane = new JTextPane();
        textPane.setEditable(false);
        textPane.setOpaque(false);
        textPane.setBorder(null);

        // Use monospaced font like the editor
        Font editorFont = EditorColorsManager.getInstance().getGlobalScheme().getEditorFontName() != null ?
                new Font(EditorColorsManager.getInstance().getGlobalScheme().getEditorFontName(), Font.PLAIN, 13) :
                new Font(Font.MONOSPACED, Font.PLAIN, 13);
        textPane.setFont(editorFont);

        contentPanel.add(textPane, BorderLayout.NORTH);

        scrollPane = new JBScrollPane(contentPanel);
        scrollPane.setBorder(JBUI.Borders.empty());
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);

        add(scrollPane, BorderLayout.CENTER);
    }

    public void displayVariables(@NotNull TimelineReader.Entry entry) {
        textPane.setText("");
        Document doc = textPane.getDocument();

        try {
            // Add Header
            SimpleAttributeSet headerStyle = new SimpleAttributeSet();
            StyleConstants.setBold(headerStyle, true);
            StyleConstants.setFontFamily(headerStyle, textPane.getFont().getFamily());
            StyleConstants.setFontSize(headerStyle, 14);
            StyleConstants.setForeground(headerStyle, JBColor.foreground());

            doc.insertString(doc.getLength(), "VARIABLES AND OBJECTS:\n", headerStyle);
            doc.insertString(doc.getLength(), "──────────────────────────────\n\n", getStyle(JBColor.GRAY));

            List<Variable> variables = parseVariables(entry.variablesRaw);

            if (variables.isEmpty()) {
                doc.insertString(doc.getLength(), "No variables at this execution point", getStyle(JBColor.GRAY, true));
            } else {
                for (Variable var : variables) {
                    appendVariable(doc, var);
                }
            }
        } catch (BadLocationException e) {
            e.printStackTrace();
        }

        contentPanel.revalidate();
        contentPanel.repaint();
        SwingUtilities.invokeLater(() -> scrollPane.getViewport().setViewPosition(new Point(0, 0)));
    }

    private void appendVariable(Document doc, Variable var) throws BadLocationException {
        // We want to format like: Type name = value;
        // e.g., int i = 2;
        // String text = "hello";

        // 1. Type (Keyword color, usually orange/purple)
        String type = var.type.isEmpty() ? "var" : var.type;
        // Simplify Java types (e.g. java.lang.String -> String)
        if (type.startsWith("java.lang.")) {
            type = type.substring(10);
        }

        Color typeColor = new JBColor(new Color(0, 0, 128), new Color(204, 120, 50));
        doc.insertString(doc.getLength(), type + " ", getStyle(typeColor, false));

        // 2. Name (Default text color)
        doc.insertString(doc.getLength(), var.name, getStyle(JBColor.foreground(), false));

        String displayValue = formatValue(var.value, type);

        // 3. Equals sign
        if (!displayValue.equals("") && !displayValue.contains("Collecting data") && !displayValue.contains("size =")) doc.insertString(doc.getLength(), " = ", getStyle(JBColor.foreground(), false));

        // 4. Value (Syntax highlighted)
        Color valueColor = getValueColor(var.value, type);
        if (!displayValue.contains("Collecting data") && !displayValue.contains("size =")) {
            doc.insertString(doc.getLength(), displayValue + ";\n", getStyle(valueColor, false));
        }
    }

    private String formatValue(String value, String type) {
        if (value.equals("null")) {
            return "null";
        }

        // If it's a string that doesn't have quotes yet, add them for display
        if (type.equals("String") && !value.startsWith("\"") && !value.endsWith("\"")) {
            return "\"" + value + "\"";
        }

        // If it's a char that doesn't have single quotes, add them
        if (type.equals("char") || type.equals("Character")) {
            if (!value.startsWith("'") && !value.endsWith("'")) {
                return "'" + value + "'";
            }
        }

        return value;
    }

    private SimpleAttributeSet getStyle(Color color) {
        return getStyle(color, false);
    }

    private SimpleAttributeSet getStyle(Color color, boolean italic) {
        SimpleAttributeSet style = new SimpleAttributeSet();
        StyleConstants.setForeground(style, color);
        StyleConstants.setFontFamily(style, textPane.getFont().getFamily());
        StyleConstants.setItalic(style, italic);
        return style;
    }

    private Color getValueColor(String value, String type) {
        if (value.equals("null")) {
            return new JBColor(new Color(128, 128, 128), new Color(128, 128, 128)); // Gray
        }

        if (type.equals("String") || (value.startsWith("\"") && value.endsWith("\""))) {
            return new JBColor(new Color(0, 128, 0), new Color(106, 135, 89)); // Green strings
        }

        if (type.equals("int") || type.equals("Integer") ||
                type.equals("double") || type.equals("Double") ||
                type.equals("float") || type.equals("Float") ||
                type.equals("long") || type.equals("Long")) {
            return new JBColor(new Color(0, 0, 255), new Color(104, 151, 187)); // Blue numbers
        }

        if (type.equals("boolean") || type.equals("Boolean") ||
                value.equals("true") || value.equals("false")) {
            return new JBColor(new Color(0, 0, 128), new Color(204, 120, 50)); // Orange/Purple keywords
        }

        // Default text color for objects
        return JBColor.foreground();
    }

    private List<Variable> parseVariables(String variablesRaw) {
        List<Variable> variables = new java.util.ArrayList<>();
        if (variablesRaw == null || variablesRaw.trim().isEmpty()) {
            return variables;
        }

        String[] entries = variablesRaw.split("\\},\\{");
        for (String entry : entries) {
            String cleanEntry = entry.replace("{", "").replace("}", "");

            String name = extractValue(cleanEntry, "name");
            String type = extractValue(cleanEntry, "type");
            String value = extractValue(cleanEntry, "value");

            if (name != null) {
                variables.add(new Variable(name, type != null ? type : "", value != null ? value : ""));
            }
        }

        return variables;
    }

    private String extractValue(String json, String key) {
        Pattern pattern = Pattern.compile("\"" + key + "\":\"((?:\\\\.|[^\"\\\\])*)\"");
        Matcher matcher = pattern.matcher(json);
        if (matcher.find()) {
            return unescapeJson(matcher.group(1));
        }
        return null;
    }

    private String unescapeJson(String str) {
        if (str == null) return "";
        return str.replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t");
    }

    private static class Variable {
        final String name;
        final String type;
        final String value;

        Variable(String name, String type, String value) {
            this.name = name;
            this.type = type;
            this.value = value;
        }
    }
}