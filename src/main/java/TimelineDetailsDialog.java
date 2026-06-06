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
 * so nested-loop iterations appear as children) and details of the selected
 * iteration on the right. Previous / Next / Show list buttons allow navigation
 * without reopening the window.
 */
public class TimelineDetailsDialog extends DialogWrapper {

    private final int line;
    private final List<TimelineReader.Entry> entries;

    private final JTree tree;
    private final DefaultTreeModel treeModel;
    private final JTextArea detailsArea = new JTextArea();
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
        this.line = line;
        this.entries = entries;

        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Line " + line);
        for (TimelineReader.Entry e : entries) {
            DefaultMutableTreeNode node = new DefaultMutableTreeNode(new IterNode(e, false));
            for (TimelineReader.Entry child : e.nested) {
                node.add(new DefaultMutableTreeNode(new IterNode(child, true)));
            }
            root.add(node);
        }
        treeModel = new DefaultTreeModel(root);
        tree = new JTree(treeModel);
        tree.setRootVisible(false);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);

        setTitle("Line " + line + " — iterations");
        setModal(false);
        init();
    }

    /** Wrapper so tree shows a friendly label but we keep the Entry. */
    private static final class IterNode {
        final TimelineReader.Entry entry;
        final boolean nested;
        IterNode(TimelineReader.Entry entry, boolean nested) {
            this.entry = entry;
            this.nested = nested;
        }
        @Override
        public String toString() {
            String prefix = nested ? "↳ line " + entry.line + " — iteration " : "Iteration ";
            return prefix + entry.iteration;
        }
    }

    @Override
    protected JComponent createCenterPanel() {
        detailsArea.setEditable(false);
        detailsArea.setLineWrap(true);
        detailsArea.setWrapStyleWord(true);

        // RIGHT side has two cards: a hint ("select an iteration") and the details view.
        rightPanel.setLayout(cardLayout);

        JPanel hint = new JPanel(new BorderLayout());
        hint.add(new JLabel("Select an iteration on the left.", SwingConstants.CENTER),
                BorderLayout.CENTER);

        JPanel details = new JPanel(new BorderLayout());
        details.add(new JBScrollPane(detailsArea), BorderLayout.CENTER);

        JPanel navBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        navBar.add(prevButton);
        navBar.add(nextButton);
        navBar.add(listButton);
        details.add(navBar, BorderLayout.SOUTH);

        rightPanel.add(hint, CARD_LIST);
        rightPanel.add(details, CARD_DETAILS);
        cardLayout.show(rightPanel, CARD_LIST);

        // Selecting a node in the tree shows its details on the right (window stays open).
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

        OnePixelSplitter splitter = new OnePixelSplitter(false, 0.35f);
        splitter.setFirstComponent(new JBScrollPane(tree));
        splitter.setSecondComponent(rightPanel);

        JPanel main = new JPanel(new BorderLayout());
        main.setPreferredSize(new Dimension(700, 420));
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
        String vars = (entry.variablesRaw == null || entry.variablesRaw.isBlank())
                ? "(no variables)"
                : entry.variablesRaw.replace("},{", "}\n{");

        detailsArea.setText(
                "Line: " + entry.line + "\n"
                        + "Iteration: " + entry.iteration + "\n\n"
                        + "Variables:\n" + vars);
        detailsArea.setCaretPosition(0);

        // Update navigation buttons based on position among siblings.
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
        // Only a Close button; navigation lives inside the panel.
        return new Action[]{getCancelAction()};
    }
}
