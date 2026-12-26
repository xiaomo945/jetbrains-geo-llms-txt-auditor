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
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public final class LiveAuditAction extends AnAction implements DumbAware {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;
        String input = Messages.showInputDialog(
                project,
                "Enter a public domain to run a live AI crawl audit via api.useaitools.me (10 free checks/day):",
                "Live GEO Audit",
                Messages.getQuestionIcon(),
                "useaitools.me",
                null
        );
        String domain = GeoAuditorEngine.sanitizeDomain(input);
        if (domain.isEmpty()) return;

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Running live GEO audit for " + domain, false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    String url = GeoAuditorEngine.API_ORIGIN + "/v1/public/geo-quick-check?domain=" +
                            URLEncoder.encode(domain, StandardCharsets.UTF_8);
                    HttpRequest req = HttpRequest.newBuilder()
                            .uri(URI.create(url))
                            .timeout(Duration.ofSeconds(15))
                            .header("Accept", "application/json")
                            .GET()
                            .build();
                    HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                    String body = resp.body() == null ? "" : resp.body();
                    ApplicationManager.getApplication().invokeLater(() ->
                            GeoAuditorToolWindowFactory.updateResults(
                                    project,
                                    "Live GEO Audit HTTP " + resp.statusCode() + " for " + domain,
                                    body + "\n\nFull Web Report: " + GeoAuditorEngine.AUDIT_HUB_URL + "?d=" + domain
                            ));
                } catch (Exception ex) {
                    ApplicationManager.getApplication().invokeLater(() ->
                            GeoAuditorToolWindowFactory.updateResults(project, "Live audit error: " + ex.getMessage(), ex.toString()));
                }
            }
        });
    }
}
