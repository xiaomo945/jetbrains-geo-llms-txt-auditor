package me.useaitools.geoauditor;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.actionSystem.ex.ActionUtil;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBPanel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.NotNull;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class GeoAuditorToolWindowFactory implements ToolWindowFactory, DumbAware {

    private static final Map<Project, JTextArea> OUTPUT_BY_PROJECT = new ConcurrentHashMap<>();
    private static final Map<Project, JBLabel> STATUS_BY_PROJECT = new ConcurrentHashMap<>();

    public static void updateResults(Project project, String statusLine, String body) {
        if (project == null) return;
        JBLabel lbl = STATUS_BY_PROJECT.get(project);
        if (lbl != null) lbl.setText(statusLine);
        JTextArea area = OUTPUT_BY_PROJECT.get(project);
        if (area != null) {
            area.setText(body);
            area.setCaretPosition(0);
        }
    }

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        JBPanel<?> root = new JBPanel<>(new BorderLayout(0, 8));
        root.setBorder(JBUI.Borders.empty(10));

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JBLabel title = new JBLabel("AI SEO, llms.txt & GEO Auditor (UseAITools.me)");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        top.add(title);
        top.add(Box.createVerticalStrut(4));

        JBLabel status = new JBLabel("Ready. 100-point local & live AI search visibility audit.");
        STATUS_BY_PROJECT.put(project, status);
        top.add(status);
        top.add(Box.createVerticalStrut(8));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        buttons.add(makeActionButton(project, "Scan Workspace", "me.useaitools.geoauditor.ScanWorkspace"));
        buttons.add(makeActionButton(project, "Live Crawl Audit", "me.useaitools.geoauditor.LiveAudit"));
        buttons.add(makeActionButton(project, "Copy GEO Badge", "me.useaitools.geoauditor.CopyBadge"));
        buttons.add(makeActionButton(project, "Generate llms.txt", "me.useaitools.geoauditor.GenerateLlms"));
        buttons.add(makeActionButton(project, "Leaderboard", "me.useaitools.geoauditor.OpenLeaderboard"));

        JButton submitBtn = new JButton("Fast-Track $49");
        submitBtn.addActionListener(e -> BrowserUtil.browse(GeoAuditorEngine.SUBMIT_FAST49_URL));
        buttons.add(submitBtn);

        top.add(buttons);
        root.add(top, BorderLayout.NORTH);

        JTextArea output = new JTextArea();
        output.setEditable(false);
        output.setLineWrap(true);
        output.setWrapStyleWord(true);
        output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        output.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        output.setText(
                "Calibrated 100-Point GEO Auditor Ready (UseAITools.me).\n\n" +
                "Weights:\n" +
                "  - /llms.txt readiness: 30 pts\n" +
                "  - /llms-full.txt deep docs: 20 pts\n" +
                "  - JSON-LD @graph schema: 25 pts\n" +
                "  - SSR pricing clarity: 15 pts\n" +
                "  - robots.txt AI crawler rules: 10 pts\n\n" +
                "Live checks (10 free/day): https://api.useaitools.me"
        );
        OUTPUT_BY_PROJECT.put(project, output);

        root.add(new JBScrollPane(output), BorderLayout.CENTER);
        Content content = ContentFactory.getInstance().createContent(root, "", false);
        toolWindow.getContentManager().addContent(content);
    }

    private static JButton makeActionButton(Project project, String label, String actionId) {
        JButton btn = new JButton(label);
        btn.addActionListener(e -> {
            AnAction action = ActionManager.getInstance().getAction(actionId);
            if (action != null) {
                DataContext ctx = dataId -> CommonDataKeys.PROJECT.is(dataId) ? project : null;
                ActionUtil.invokeAction(action, ctx, ActionPlaces.TOOLWINDOW_CONTENT, null, null);
            }
        });
        return btn;
    }
}
