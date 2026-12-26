package me.useaitools.geoauditor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GeoAuditorEngine {

    public static final String TRACK_A_ORIGIN = "https://useaitools.me";
    public static final String API_ORIGIN = "https://api.useaitools.me";
    public static final String SUBMIT_FAST49_URL = TRACK_A_ORIGIN + "/submit/?tier=fast49&utm_source=jetbrains&utm_medium=marketplace&utm_campaign=exp011_geo_auditor";
    public static final String SUBMIT_FEATURED199_URL = TRACK_A_ORIGIN + "/submit/?tier=featured199&utm_source=jetbrains&utm_medium=marketplace&utm_campaign=exp011_geo_auditor";
    public static final String LEADERBOARD_URL = TRACK_A_ORIGIN + "/leaderboard/";
    public static final String AUDIT_HUB_URL = TRACK_A_ORIGIN + "/audit/";
    public static final String BADGES_HUB_URL = TRACK_A_ORIGIN + "/badges/";

    private static final List<String> AI_CRAWLERS = List.of("GPTBot", "OAI-SearchBot", "PerplexityBot", "ClaudeBot");

    private static final Pattern MD_LINK = Pattern.compile("^[-*]\\s+\\[([^\\]]+)]\\(([^)\\s]+)\\)(?::\\s*(.*))?$");
    private static final Pattern LD_JSON_SCRIPT = Pattern.compile("<script[^>]*type=[\"']application/ld\\+json[\"'][^>]*>([\\s\\S]*?)</script>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ENTITY_TYPE = Pattern.compile("\"@type\"\\s*:\\s*\"?(?:SoftwareApplication|WebApplication|Organization|Product|FAQPage)", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXPLICIT_PRICE = Pattern.compile("(?:\\$|USD\\s*|EUR\\s*|€|£)\\s?\\d{1,4}(?:,\\d{3})*(?:\\.\\d{2})?", Pattern.CASE_INSENSITIVE);
    private static final Pattern PRICE_CADENCE = Pattern.compile("\\b(?:/mo|/month|per month|/yr|/year|annually|one-time|free tier|starter|pro|enterprise)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTACT_SALES = Pattern.compile("\\b(?:contact sales|request pricing|book a demo)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SPA_ROOT = Pattern.compile("id=[\"'](?:root|app|__next)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL_HOST = Pattern.compile("https?://([a-z0-9.-]+)", Pattern.CASE_INSENSITIVE);

    private GeoAuditorEngine() {}

    public static final class Finding {
        public final String severity;
        public final String code;
        public final String target;
        public final int line;
        public final String detail;

        public Finding(String severity, String code, String target, int line, String detail) {
            this.severity = severity;
            this.code = code;
            this.target = target;
            this.line = line;
            this.detail = detail;
        }
    }

    public static final class AuditResult {
        public final int score;
        public final String grade;
        public final int llmsTxtScore;
        public final int llmsFullScore;
        public final int jsonLdScore;
        public final int pricingSsrScore;
        public final int robotsTxtScore;
        public final String guessedDomain;
        public final List<String> scannedFiles;
        public final List<Finding> findings;

        public AuditResult(int llmsTxtScore, int llmsFullScore, int jsonLdScore, int pricingSsrScore,
                           int robotsTxtScore, String guessedDomain, List<String> scannedFiles, List<Finding> findings) {
            this.llmsTxtScore = llmsTxtScore;
            this.llmsFullScore = llmsFullScore;
            this.jsonLdScore = jsonLdScore;
            this.pricingSsrScore = pricingSsrScore;
            this.robotsTxtScore = robotsTxtScore;
            this.score = llmsTxtScore + llmsFullScore + jsonLdScore + pricingSsrScore + robotsTxtScore;
            this.grade = gradeForScore(this.score);
            this.guessedDomain = guessedDomain == null ? "" : guessedDomain;
            this.scannedFiles = scannedFiles;
            this.findings = findings;
        }
    }

    public static String gradeForScore(int score) {
        if (score >= 90) return "A";
        if (score >= 75) return "B";
        if (score >= 55) return "C";
        if (score >= 35) return "D";
        return "F";
    }

    public static String sanitizeDomain(String raw) {
        if (raw == null) return "";
        String clean = raw.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) return "";
        if (clean.startsWith("http://") || clean.startsWith("https://")) {
            clean = clean.replaceFirst("^https?://", "");
        }
        for (String sep : new String[]{"/", "?", "#", ":"}) {
            int idx = clean.indexOf(sep);
            if (idx >= 0) clean = clean.substring(0, idx);
        }
        clean = clean.trim();
        if (clean.isEmpty() || clean.length() > 253 || !clean.contains(".")) return "";
        if (clean.startsWith("localhost") || clean.startsWith("127.0.0.1") || clean.startsWith("0.0.0.0")
                || clean.startsWith("10.") || clean.startsWith("192.168.")) return "";
        if (!clean.matches("^[a-z0-9.-]+$") || clean.startsWith(".") || clean.endsWith(".") || clean.contains("..")) return "";
        return clean;
    }

    private static boolean isHtmlSoft404(String text) {
        String s = text == null ? "" : text.trim();
        if (s.length() > 600) s = s.substring(0, 600);
        String low = s.toLowerCase(Locale.ROOT);
        return low.startsWith("<!doctype html") || low.startsWith("<html") || low.contains("<head>") || low.contains("<head ");
    }

    public static int auditLlmsTxt(String raw, List<Finding> findings) {
        String text = raw == null ? "" : raw.replace("\r\n", "\n");
        if (text.isBlank()) {
            findings.add(new Finding("HIGH", "LLMS_TXT_EMPTY", "llms.txt", 1,
                    "llms.txt is empty. Add a '# Project Name' H1, '> summary', '## Docs' sections, and >=3 HTTPS Markdown links."));
            return 0;
        }
        if (isHtmlSoft404(text)) {
            findings.add(new Finding("CRITICAL", "LLMS_TXT_HTML_SOFT404", "llms.txt", 1,
                    "llms.txt contains HTML tags instead of plain-text Markdown (-30 pts)."));
            return 0;
        }
        String[] lines = text.split("\n", -1);
        int firstNonEmpty = -1;
        int h1Count = 0, firstH1Idx = -1, firstSummaryIdx = -1, h2Count = 0, validLinks = 0, descLinks = 0;
        String summary = "";
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            if (firstNonEmpty < 0) firstNonEmpty = i;
            if (line.startsWith("# ") && !line.startsWith("## ")) {
                h1Count++;
                if (firstH1Idx < 0) firstH1Idx = i;
            } else if (line.startsWith("> ")) {
                if (summary.isEmpty()) {
                    summary = line.substring(2).trim();
                    firstSummaryIdx = i;
                }
            } else if (line.startsWith("## ")) {
                h2Count++;
            } else if (line.startsWith("- ") || line.startsWith("* ")) {
                Matcher m = MD_LINK.matcher(line);
                if (m.matches()) {
                    validLinks++;
                    if (m.group(2).toLowerCase(Locale.ROOT).startsWith("http://")) {
                        findings.add(new Finding("WARN", "LLMS_INSECURE_HTTP_LINK", m.group(2), i + 1,
                                "Use https:// URLs in llms.txt so AI citation agents treat links as canonical."));
                    }
                    String d = m.group(3) == null ? "" : m.group(3).trim();
                    if (d.length() >= 6) descLinks++;
                } else {
                    findings.add(new Finding("WARN", "LLMS_MALFORMED_LINK", line.substring(0, Math.min(48, line.length())), i + 1,
                            "Use standard '- [Page Title](https://domain.com/path): short summary' format."));
                }
            }
        }
        boolean singleH1First = h1Count == 1 && firstH1Idx == firstNonEmpty;
        boolean hasSummary = !summary.isEmpty() && firstSummaryIdx > firstH1Idx && summary.length() >= 25;
        boolean hasDesc = validLinks > 0 && descLinks >= (int) Math.ceil(validLinks * 0.6);

        if (!singleH1First) {
            findings.add(new Finding("HIGH", "LLMS_MISSING_H1", "llms.txt", 1, "Start llms.txt with a single '# Product Name' H1 header on line 1."));
        }
        if (!hasSummary) {
            findings.add(new Finding("WARN", "LLMS_MISSING_SUMMARY", "llms.txt", Math.max(1, firstH1Idx + 2),
                    "Add a '> concise product summary (>=25 chars)' blockquote directly below H1."));
        }
        if (h2Count == 0) {
            findings.add(new Finding("WARN", "LLMS_MISSING_H2_SECTIONS", "llms.txt", 1,
                    "Group links under '## Docs', '## Pricing', or '## API' H2 headings."));
        }
        if (validLinks < 3) {
            findings.add(new Finding("HIGH", "LLMS_TOO_FEW_LINKS", "llms.txt", 1,
                    "Only " + validLinks + " valid Markdown link(s) found; include at least 3 canonical URLs."));
        } else if (!hasDesc) {
            findings.add(new Finding("WARN", "LLMS_LOW_LINK_CONTEXT", "llms.txt", 1,
                    "Add ': concise explanation' after >=60% of Markdown links to boost LLM retrieval precision."));
        }

        int score = 0;
        if (singleH1First) score += 8;
        else if (h1Count > 0) score += 4;
        if (hasSummary) score += 6;
        if (h2Count >= 1) score += 4;
        if (validLinks >= 3) score += 8;
        else if (validLinks >= 1) score += 4;
        if (hasDesc) score += 4;
        return Math.min(30, score);
    }

    public static int auditLlmsFull(String raw, List<Finding> findings) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            findings.add(new Finding("HIGH", "LLMS_FULL_EMPTY", "llms-full.txt", 1,
                    "llms-full.txt is empty. Include full markdown docs & pricing facts for deep AI citations."));
            return 0;
        }
        if (isHtmlSoft404(text)) {
            findings.add(new Finding("CRITICAL", "LLMS_FULL_HTML_SOFT404", "llms-full.txt", 1,
                    "llms-full.txt contains HTML instead of plain Markdown context (-20 pts)."));
            return 0;
        }
        if (text.length() < 200) {
            findings.add(new Finding("WARN", "LLMS_FULL_THIN", "llms-full.txt", 1,
                    "llms-full.txt is only " + text.length() + " chars; expand to >=200 chars with specs & pricing."));
            return 10;
        }
        return 20;
    }

    public static int auditRobotsTxt(String raw, List<Finding> findings) {
        String text = raw == null ? "" : raw.replace("\r\n", "\n");
        if (text.isBlank()) {
            findings.add(new Finding("HIGH", "ROBOTS_EMPTY", "robots.txt", 1,
                    "robots.txt is empty. Add explicit Allow: / directives for GPTBot, OAI-SearchBot, PerplexityBot, and ClaudeBot."));
            return 0;
        }
        List<String> activeAgents = new ArrayList<>();
        Map<String, Integer> blocked = new LinkedHashMap<>();
        Set<String> allowed = new HashSet<>();
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String clean = lines[i].replaceFirst("#.*$", "").trim();
            if (clean.isEmpty()) {
                activeAgents.clear();
                continue;
            }
            if (clean.toLowerCase(Locale.ROOT).startsWith("user-agent:")) {
                activeAgents.add(clean.substring(11).trim());
            } else if (clean.toLowerCase(Locale.ROOT).startsWith("disallow:")) {
                String p = clean.substring(9).trim();
                if ("/".equals(p)) {
                    for (String ua : activeAgents) {
                        if ("*".equals(ua)) {
                            for (String bot : AI_CRAWLERS) blocked.putIfAbsent(bot, i + 1);
                        } else {
                            for (String bot : AI_CRAWLERS) {
                                if (bot.equalsIgnoreCase(ua)) blocked.put(bot, i + 1);
                            }
                        }
                    }
                }
            } else if (clean.toLowerCase(Locale.ROOT).startsWith("allow:")) {
                String p = clean.substring(6).trim();
                if ("/".equals(p) || p.isEmpty()) {
                    for (String ua : activeAgents) {
                        for (String bot : AI_CRAWLERS) {
                            if (bot.equalsIgnoreCase(ua)) {
                                allowed.add(bot);
                                blocked.remove(bot);
                            }
                        }
                    }
                }
            }
        }
        for (Map.Entry<String, Integer> entry : blocked.entrySet()) {
            findings.add(new Finding("CRITICAL", "AI_BOT_BLOCKED", entry.getKey(), entry.getValue(),
                    entry.getKey() + " is blocked by Disallow: / on line " + entry.getValue() + "."));
        }
        if (!blocked.isEmpty()) return 0;
        if (allowed.size() >= 2) return 10;
        if (allowed.size() == 1) {
            findings.add(new Finding("WARN", "ROBOTS_PARTIAL_AI_ALLOW", "robots.txt", 1,
                    "Add explicit Allow: / for GPTBot, OAI-SearchBot, PerplexityBot, and ClaudeBot."));
            return 7;
        }
        findings.add(new Finding("WARN", "ROBOTS_NO_EXPLICIT_AI_ALLOW", "robots.txt", 1,
                "Add explicit Allow: / directives for GPTBot, OAI-SearchBot, PerplexityBot, and ClaudeBot."));
        return 4;
    }

    public static int[] auditHtmlSchemaAndPricing(String raw, String filePath, List<Finding> findings) {
        String text = raw == null ? "" : raw;
        boolean hasValidLd = false, hasGraph = false, hasEntity = false;
        Matcher m = LD_JSON_SCRIPT.matcher(text);
        while (m.find()) {
            String snippet = m.group(1) == null ? "" : m.group(1);
            hasValidLd = true;
            if (snippet.contains("\"@graph\"")) hasGraph = true;
            if (ENTITY_TYPE.matcher(snippet).find()) hasEntity = true;
        }
        if (!hasValidLd && text.toLowerCase(Locale.ROOT).contains("application/ld+json")) {
            hasValidLd = true;
            if (text.contains("@graph")) hasGraph = true;
            if (text.contains("SoftwareApplication") || text.contains("WebApplication")
                    || text.contains("Organization") || text.contains("Product") || text.contains("FAQPage")) {
                hasEntity = true;
            }
        }
        int schemaScore;
        if (hasGraph && hasEntity) schemaScore = 25;
        else if (hasValidLd) {
            schemaScore = 15;
            findings.add(new Finding("WARN", "JSONLD_MISSING_GRAPH_ENTITY", filePath, 1,
                    "Upgrade JSON-LD to include '@graph' combining SoftwareApplication + Organization + Offer (+10 pts)."));
        } else {
            schemaScore = 0;
            findings.add(new Finding("HIGH", "JSONLD_MISSING", filePath, 1,
                    "No JSON-LD @graph found. Add SoftwareApplication + Offer structured data (-25 pts)."));
        }

        String visible = text
                .replaceAll("(?is)<script[\\s\\S]*?</script>", " ")
                .replaceAll("(?is)<style[\\s\\S]*?</style>", " ")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ")
                .trim();
        boolean hasPrice = EXPLICIT_PRICE.matcher(visible).find();
        boolean hasCadence = PRICE_CADENCE.matcher(visible).find();
        int pricingScore;
        if (hasPrice && hasCadence) pricingScore = 15;
        else if (hasPrice || hasCadence) {
            pricingScore = 8;
            findings.add(new Finding("WARN", "PRICING_SSR_PARTIAL", filePath, 1,
                    "Include both explicit prices and billing cadence (e.g. $49/mo or Free tier) in SSR HTML (+7 pts)."));
        } else {
            pricingScore = 0;
            boolean emptySpa = visible.length() < 250 && SPA_ROOT.matcher(text).find();
            boolean opaque = CONTACT_SALES.matcher(visible).find();
            findings.add(new Finding("WARN", emptySpa ? "PRICING_SPA_EMPTY_SHELL" : (opaque ? "PRICING_OPAQUE_CONTACT_SALES" : "PRICING_SSR_MISSING"),
                    filePath, 1,
                    emptySpa ? "Empty SPA shell hides pricing from AI crawlers; render pricing tiers in SSR HTML (-15 pts)."
                            : "Public SSR pricing tiers not detected; expose clear pricing numbers for AI search comparisons (-15 pts)."));
        }
        return new int[]{schemaScore, pricingScore};
    }

    public static AuditResult auditFiles(Map<String, String> filesMap) {
        List<Finding> findings = new ArrayList<>();
        String llmsKey = filesMap.containsKey("llms.txt") ? "llms.txt" : (filesMap.containsKey("public/llms.txt") ? "public/llms.txt" : null);
        int llmsScore;
        if (llmsKey != null) llmsScore = auditLlmsTxt(filesMap.get(llmsKey), findings);
        else {
            llmsScore = 0;
            findings.add(new Finding("HIGH", "LLMS_TXT_MISSING", "llms.txt", 1, "Missing llms.txt (or public/llms.txt). Run 'Generate Starter llms.txt' to recover +30 pts."));
        }

        String fullKey = filesMap.containsKey("llms-full.txt") ? "llms-full.txt" : (filesMap.containsKey("public/llms-full.txt") ? "public/llms-full.txt" : null);
        int fullScore;
        if (fullKey != null) fullScore = auditLlmsFull(filesMap.get(fullKey), findings);
        else {
            fullScore = 0;
            findings.add(new Finding("HIGH", "LLMS_FULL_MISSING", "llms-full.txt", 1, "Missing llms-full.txt (or public/llms-full.txt) deep context file (-20 pts)."));
        }

        String robotsKey = filesMap.containsKey("robots.txt") ? "robots.txt" : (filesMap.containsKey("public/robots.txt") ? "public/robots.txt" : null);
        int robotsScore;
        if (robotsKey != null) robotsScore = auditRobotsTxt(filesMap.get(robotsKey), findings);
        else {
            robotsScore = 0;
            findings.add(new Finding("HIGH", "ROBOTS_MISSING", "robots.txt", 1, "Missing robots.txt with explicit Allow rules for GPTBot, OAI-SearchBot, and PerplexityBot (-10 pts)."));
        }

        String[] htmlCandidates = {
                "index.html", "public/index.html", "src/index.html", "app/layout.tsx", "src/app/layout.tsx",
                "src/pages/index.astro", "pricing.html", "pricing/index.html", "app/pricing/page.tsx", "src/pages/pricing.astro"
        };
        int bestSchema = 0, bestPricing = 0, scannedHtml = 0;
        List<Finding> htmlFindings = new ArrayList<>();
        for (String rel : htmlCandidates) {
            if (!filesMap.containsKey(rel)) continue;
            scannedHtml++;
            int[] res = auditHtmlSchemaAndPricing(filesMap.get(rel), rel, htmlFindings);
            if (res[0] > bestSchema) bestSchema = res[0];
            if (res[1] > bestPricing) bestPricing = res[1];
        }
        if (scannedHtml == 0) {
            htmlFindings.add(new Finding("WARN", "NO_HTML_ENTRY_FOUND", "index.html", 1,
                    "No index.html / layout.tsx found in root; run Live AI Crawl Audit (api.useaitools.me) to verify live JSON-LD & SSR pricing."));
        } else {
            int fs = bestSchema;
            int fp = bestPricing;
            htmlFindings.removeIf(f -> (fs == 25 && f.code.startsWith("JSONLD_")) || (fp == 15 && f.code.startsWith("PRICING_")));
        }
        findings.addAll(htmlFindings);

        String guessed = guessDomain(filesMap);
        return new AuditResult(llmsScore, fullScore, bestSchema, bestPricing, robotsScore, guessed, new ArrayList<>(filesMap.keySet()), findings);
    }

    private static String guessDomain(Map<String, String> filesMap) {
        String llms = filesMap.getOrDefault("llms.txt", filesMap.getOrDefault("public/llms.txt", ""));
        Matcher m = URL_HOST.matcher(llms);
        while (m.find()) {
            String cand = sanitizeDomain(m.group(1));
            if (!cand.isEmpty() && !"github.com".equals(cand) && !"example.com".equals(cand) && !"useaitools.me".equals(cand)) {
                return cand;
            }
        }
        return "";
    }

    public static AuditResult scanDirectory(Path rootDir) throws IOException {
        String[] candidates = {
                "package.json", "llms.txt", "public/llms.txt", "llms-full.txt", "public/llms-full.txt",
                "robots.txt", "public/robots.txt", "index.html", "public/index.html", "src/index.html",
                "app/layout.tsx", "src/app/layout.tsx", "src/pages/index.astro", "pricing.html",
                "pricing/index.html", "app/pricing/page.tsx", "src/pages/pricing.astro"
        };
        Map<String, String> filesMap = new LinkedHashMap<>();
        if (rootDir != null && Files.exists(rootDir)) {
            for (String rel : candidates) {
                Path abs = rootDir.resolve(rel);
                if (Files.isRegularFile(abs)) {
                    filesMap.put(rel, Files.readString(abs, StandardCharsets.UTF_8));
                }
            }
        }
        return auditFiles(filesMap);
    }

    public static String buildStarterLlmsTxt(String projectName, String origin) {
        String cleanName = (projectName == null || projectName.isBlank()) ? "Your AI Product" : projectName.trim();
        String cleanOrigin = (origin == null || origin.isBlank()) ? "https://yourproduct.com" : origin.trim().replaceAll("/+$", "");
        return "# " + cleanName + "\n\n" +
                "> " + cleanName + " helps teams ship faster with transparent self-serve pricing, clear API documentation, and verifiable product specifications.\n\n" +
                "## Core Pages\n" +
                "- [Product Overview](" + cleanOrigin + "/): Primary product capabilities, architecture, and live quickstart.\n" +
                "- [Pricing & Plans](" + cleanOrigin + "/pricing): Transparent monthly and annual tiers with explicit billing terms.\n" +
                "- [Documentation & API](" + cleanOrigin + "/docs): Technical integration guides, schema specs, and examples.\n\n" +
                "## Optional\n" +
                "- [Changelog & Releases](" + cleanOrigin + "/changelog): Recent product updates and security improvements.\n";
    }

    public static String buildBadgeMarkdown(String domain) {
        String safe = sanitizeDomain(domain);
        if (safe.isEmpty()) safe = "useaitools.me";
        String badgeUrl = API_ORIGIN + "/v1/badge/geo/" + safe + ".svg?theme=dark&style=pill";
        String targetUrl = TRACK_A_ORIGIN + "/audit/?d=" + safe;
        return "[![Verified on UseAITools.me - Live GEO Score for " + safe + "](" + badgeUrl + ")](" + targetUrl + ")";
    }

    public static String buildMarkdownReport(AuditResult res) {
        StringBuilder sb = new StringBuilder();
        sb.append("# AI SEO, llms.txt & GEO Readiness Audit Report\n\n");
        sb.append("- **Score**: ").append(res.score).append(" / 100 (Grade ").append(res.grade).append(")\n");
        sb.append("- **Breakdown**: llms.txt ").append(res.llmsTxtScore).append("/30 | llms-full.txt ")
                .append(res.llmsFullScore).append("/20 | JSON-LD @graph ").append(res.jsonLdScore)
                .append("/25 | SSR Pricing ").append(res.pricingSsrScore).append("/15 | robots.txt ")
                .append(res.robotsTxtScore).append("/10\n");
        sb.append("- **Scanned Files**: ").append(res.scannedFiles.size()).append("\n\n");
        if (res.findings.isEmpty()) {
            sb.append("Excellent! Your project passes every local GEO readiness check.\n");
        } else {
            sb.append("## Actionable Fixes\n\n");
            for (Finding f : res.findings) {
                sb.append("- **[").append(f.severity).append("]** `")
                        .append(f.target).append(":").append(f.line).append("` `")
                        .append(f.code).append("`: ").append(f.detail).append("\n");
            }
        }
        sb.append("\n---\n");
        sb.append("- **Live Web GEO Auditor**: ").append(AUDIT_HUB_URL).append("\n");
        sb.append("- **Verified GEO Badges**: ").append(BADGES_HUB_URL).append("\n");
        sb.append("- **Fast-Track 48h Review & Custom GEO Pack ($49)**: ").append(SUBMIT_FAST49_URL).append("\n");
        sb.append("- **Featured Launch Spotlight ($199 / 30d)**: ").append(SUBMIT_FEATURED199_URL).append("\n");
        sb.append("- **Weekly AI Launch Leaderboard**: ").append(LEADERBOARD_URL).append("\n");
        return sb.toString();
    }
}
