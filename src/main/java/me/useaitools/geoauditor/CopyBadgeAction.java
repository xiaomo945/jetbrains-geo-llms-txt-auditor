package me.useaitools.geoauditor;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;

public final class CopyBadgeAction extends AnAction implements DumbAware {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        String input = Messages.showInputDialog(
                project,
                "Enter your product domain to copy its verified live GEO SVG badge (Markdown):",
                "Copy Verified GEO Badge",
                Messages.getQuestionIcon(),
                "yourproduct.com",
                null
        );
        String domain = GeoAuditorEngine.sanitizeDomain(input);
        if (domain.isEmpty()) return;
        String snippet = GeoAuditorEngine.buildBadgeMarkdown(domain);
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(snippet), null);
        GeoAuditorToolWindowFactory.updateResults(project, "Copied live GEO badge snippet for " + domain,
                snippet + "\n\nCustomize HTML/JSX styles at: " + GeoAuditorEngine.BADGES_HUB_URL);
        Messages.showInfoMessage(project, "Verified GEO SVG badge Markdown copied to clipboard.", "Badge Copied");
    }
}
