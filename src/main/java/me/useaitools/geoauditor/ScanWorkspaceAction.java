package me.useaitools.geoauditor;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

public final class ScanWorkspaceAction extends AnAction implements DumbAware {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null || project.getBasePath() == null) return;
        Path root = Path.of(project.getBasePath());

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Running 100-pt GEO readiness audit", false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    GeoAuditorEngine.AuditResult res = GeoAuditorEngine.scanDirectory(root);
                    String status = String.format("GEO Score: %d/100 (Grade %s) | %d file(s), %d issue(s)",
                            res.score, res.grade, res.scannedFiles.size(), res.findings.size());
                    String md = GeoAuditorEngine.buildMarkdownReport(res);
                    ApplicationManager.getApplication().invokeLater(() ->
                            GeoAuditorToolWindowFactory.updateResults(project, status, md));
                } catch (Exception ex) {
                    ApplicationManager.getApplication().invokeLater(() ->
                            GeoAuditorToolWindowFactory.updateResults(project, "Audit error: " + ex.getMessage(), ex.toString()));
                }
            }
        });
    }
}
