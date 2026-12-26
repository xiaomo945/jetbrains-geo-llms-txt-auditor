package me.useaitools.geoauditor;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class GenerateLlmsAction extends AnAction implements DumbAware {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null || project.getBasePath() == null) return;
        String origin = Messages.showInputDialog(
                project,
                "Enter your canonical HTTPS site origin for starter llms.txt:",
                "Generate Starter llms.txt",
                Messages.getQuestionIcon(),
                "https://yourproduct.com",
                null
        );
        if (origin == null || origin.isBlank()) return;
        try {
            Path target = Path.of(project.getBasePath()).resolve("llms.txt");
            if (Files.exists(target)) {
                int confirm = Messages.showYesNoDialog(project, "llms.txt already exists. Overwrite it?", "Confirm Overwrite", Messages.getQuestionIcon());
                if (confirm != Messages.YES) return;
            }
            String content = GeoAuditorEngine.buildStarterLlmsTxt(project.getName(), origin);
            Files.writeString(target, content, StandardCharsets.UTF_8);
            ApplicationManager.getApplication().invokeLater(() ->
                    GeoAuditorToolWindowFactory.updateResults(project, "Generated starter llms.txt in project root", content));
        } catch (Exception ex) {
            Messages.showErrorDialog(project, "Failed to write llms.txt: " + ex.getMessage(), "Write Error");
        }
    }
}
