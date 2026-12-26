package me.useaitools.geoauditor;

import org.junit.jupiter.api.Test;
import java.util.LinkedHashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class GeoAuditorEngineTest {

    @Test
    void scoresFullReadyWorkspaceAsGradeA() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("llms.txt", GeoAuditorEngine.buildStarterLlmsTxt("Acme AI", "https://acme.ai"));
        files.put("llms-full.txt", "# Acme AI Full Documentation\n\n".repeat(15));
        files.put("robots.txt", """
                User-agent: GPTBot
                Allow: /
                User-agent: OAI-SearchBot
                Allow: /
                User-agent: PerplexityBot
                Allow: /
                User-agent: ClaudeBot
                Allow: /
                """);
        files.put("index.html", """
                <html><head>
                <script type="application/ld+json">
                {"@graph":[{"@type":"SoftwareApplication","name":"Acme"},{"@type":"Organization","name":"Acme"}]}
                </script>
                </head><body><p>Pro plan: $49/mo billed monthly. Free tier available.</p></body></html>
                """);
        GeoAuditorEngine.AuditResult res = GeoAuditorEngine.auditFiles(files);
        assertEquals(100, res.score);
        assertEquals("A", res.grade);
        assertEquals(0, res.findings.size());
    }

    @Test
    void enforcesPureTrackABrandIsolationAndFlagsBlockedBots() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("llms.txt", "<!doctype html><html><head></head></html>");
        files.put("robots.txt", "User-agent: *\nDisallow: /\n");
        GeoAuditorEngine.AuditResult res = GeoAuditorEngine.auditFiles(files);
        assertEquals(0, res.llmsTxtScore);
        assertEquals(0, res.robotsTxtScore);
        assertTrue(res.findings.stream().anyMatch(f -> "LLMS_TXT_HTML_SOFT404".equals(f.code)));
        assertTrue(res.findings.stream().anyMatch(f -> "AI_BOT_BLOCKED".equals(f.code)));

        String md = GeoAuditorEngine.buildMarkdownReport(res);
        assertTrue(md.contains("useaitools.me"));
        assertFalse(md.toLowerCase().contains("tryouraitools"));
        assertFalse(md.toLowerCase().contains("creem"));
        assertFalse(md.contains("\u2014"));
    }
}
