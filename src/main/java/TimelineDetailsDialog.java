import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.OnePixelSplitter;
import com.intellij.ui.components.JBScrollPane;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.*;
import java.util.List;

/**
 * Non-modal window showing iterations of a line on the left (as an expandable tree
 * so nested-loop iterations appear as children) and beautifully formatted variable
 * details on the right with syntax highlighting.
 */
public class TimelineDetailsDialog extends DialogWrapper {

    private final Project project;
    private final int line;
    private final List<TimelineReader.Entry> entries;

    private final JTree tree;
    private final DefaultTreeModel treeModel;
    private final VariableDisplayPanel variablePanel;
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel rightPanel = new JPanel();

    private static final String CARD_LIST = "list";
    private static final String CARD_DETAILS = "details";

    private final JButton prevButton = new JButton("◀ Previous");
    private final JButton nextButton = new JButton("Next ▶");
    private final JButton listButton = new JButton("Back to list");

    public TimelineDetailsDialog(@Nullable Project project,
                                 int line,
                                 @NotNull List<TimelineReader.Entry> entries) {
        super(project, false); // non-modal
        this.project = project;
        this.line = line;
        this.entries = entries;

        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Line " + line);
        for (TimelineReader.Entry e : entries) {
            root.add(new DefaultMutableTreeNode(new IterNode(e)));
        }
        treeModel = new DefaultTreeModel(root);
        tree = new JTree(treeModel);
        tree.setRootVisible(false);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);

        variablePanel = new VariableDisplayPanel(project);

        setTitle("Line " + line + " — Timeline Iterations");
        setModal(false);
        init();
    }

    /** Wrapper so tree shows a friendly label but we keep the Entry. */
    private static final class IterNode {
        final TimelineReader.Entry entry;
        IterNode(TimelineReader.Entry entry) {
            this.entry = entry;
        }
        @Override
        public String toString() {
            return "Iteration " + entry.iteration;
        }
    }

    @Override
    protected JComponent createCenterPanel() {
        // RIGHT side has two cards: a hint (\"select an iteration\") and the details view.
        rightPanel.setLayout(cardLayout);

        // Create hint panel
        JPanel hint = new JPanel(new BorderLayout());
        JLabel hintLabel = new JLabel("<html><center>" +
                "<h3>Select an iteration</h3>" +
                "<p>Choose an iteration from the tree on the left<br>" +
                "to see variables with syntax highlighting</p>" +
                "</center></html>", SwingConstants.CENTER);
        hintLabel.setBorder(BorderFactory.createEmptyBorder(50, 20, 50, 20));
        hint.add(hintLabel, BorderLayout.CENTER);

        // Create details panel with navigation
        JPanel details = new JPanel(new BorderLayout());
        details.add(variablePanel, BorderLayout.CENTER);

        JPanel navBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        navBar.add(prevButton);
        navBar.add(nextButton);
        navBar.add(listButton);
        details.add(navBar, BorderLayout.SOUTH);

        rightPanel.add(hint, CARD_LIST);
        rightPanel.add(details, CARD_DETAILS);
        cardLayout.show(rightPanel, CARD_LIST);

        // Selecting a node in the tree shows its details on the right
        tree.addTreeSelectionListener(e -> {
            IterNode node = selectedIterNode();
            if (node != null) {
                showEntry(node.entry);
            }
        });

        prevButton.addActionListener(e -> step(-1));
        nextButton.addActionListener(e -> step(+1));
        listButton.addActionListener(e -> {
            tree.clearSelection();
            cardLayout.show(rightPanel, CARD_LIST);
        });

        // Create splitter
        OnePixelSplitter splitter = new OnePixelSplitter(false, 0.3f);
        splitter.setFirstComponent(new JBScrollPane(tree));
        splitter.setSecondComponent(rightPanel);

        JPanel main = new JPanel(new BorderLayout());
        main.setPreferredSize(new Dimension(900, 500));
        main.add(splitter, BorderLayout.CENTER);
        return main;
    }

    @Nullable
    private IterNode selectedIterNode() {
        TreePath path = tree.getSelectionPath();
        if (path == null) return null;
        Object userObj = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        return (userObj instanceof IterNode) ? (IterNode) userObj : null;
    }

    /** Moves selection to the previous/next sibling iteration in the tree. */
    private void step(int delta) {
        TreePath path = tree.getSelectionPath();
        if (path == null) return;

        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
        DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
        if (parent == null) return;

        int index = parent.getIndex(node) + delta;
        if (index < 0 || index >= parent.getChildCount()) return;

        DefaultMutableTreeNode target = (DefaultMutableTreeNode) parent.getChildAt(index);
        TreePath targetPath = new TreePath(target.getPath());
        tree.setSelectionPath(targetPath);
        tree.scrollPathToVisible(targetPath);
    }

    private void showEntry(@NotNull TimelineReader.Entry entry) {
        variablePanel.displayVariables(entry);
        updateNavButtons();
        cardLayout.show(rightPanel, CARD_DETAILS);
    }

    private void updateNavButtons() {
        TreePath path = tree.getSelectionPath();
        if (path == null) {
            prevButton.setEnabled(false);
            nextButton.setEnabled(false);
            return;
        }
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
        DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
        int index = parent.getIndex(node);
        prevButton.setEnabled(index > 0);
        nextButton.setEnabled(index < parent.getChildCount() - 1);
    }

    @Override
    protected Action @NotNull [] createActions() {
        return new Action[]{getCancelAction()};
    }
}