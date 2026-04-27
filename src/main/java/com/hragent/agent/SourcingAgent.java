package com.hragent.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hragent.model.AuditLog;
import com.hragent.model.Candidate;
import com.hragent.model.JobRequisition;
import com.hragent.model.enums.CandidateStatus;
import com.hragent.repository.AuditLogRepository;
import com.hragent.repository.CandidateRepository;
import com.hragent.repository.JobRequisitionRepository;
import com.hragent.service.GroqChatService;
import com.hragent.service.TavilySearchClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * AI sourcing agent powered by Groq / Llama-3.3-70B.
 *
 * Flow:
 *  1. Recruiter triggers POST /api/requisitions/{id}/source
 *  2. SourcingController calls this service asynchronously (@Async)
 *  3. Groq agentic loop: model decides which searches to run,
 *     fetches candidate profiles, then calls save_candidates to persist them.
 *  4. Every tool call is logged to audit_log.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SourcingAgent {

    private final GroqChatService groqService;
    private final TavilySearchClient tavilyClient;
    private final JobRequisitionRepository requisitionRepository;
    private final CandidateRepository candidateRepository;
    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    private static final int MAX_PROFILE_CHARS  = 1500;  // smaller = fewer tokens per iteration
    private static final int MAX_SEARCH_RESULTS = 5;
    private static final int MAX_ITERATIONS     = 10;

    @Async("agentExecutor")
    public void sourceForRequisition(Long requisitionId) {
        log.info("Sourcing agent started for requisitionId={}", requisitionId);

        JobRequisition req = requisitionRepository.findById(requisitionId)
                .orElseThrow(() -> new IllegalArgumentException("Requisition not found: " + requisitionId));

        String requirementsText = buildRequirementsText(req);
        String systemPrompt     = buildSystemPrompt(requirementsText);
        String userMessage      = "Source candidates for the following job requisition:\n\n"
                + requirementsText
                + "\n\nBegin by searching the web for relevant candidates. "
                + "After gathering enough information (5–10 candidates), call save_candidates.";

        List<Map<String, Object>> tools = List.of(
                GroqChatService.tool(
                        "web_search",
                        "Search the web for candidates or profile information. Use targeted queries like "
                        + "'site:linkedin.com Java developer Bangalore 5 years experience'.",
                        Map.of("query", "The search query to execute")
                ),
                GroqChatService.tool(
                        "fetch_profile",
                        "Fetch and read the content of a candidate profile URL (LinkedIn, GitHub, personal site). "
                        + "Returns readable text content of the page.",
                        Map.of("url", "The full URL to fetch")
                ),
                GroqChatService.tool(
                        "save_candidates",
                        "Save discovered candidates to the database. Call this ONCE when you have gathered "
                        + "enough information about 5–10 candidates. Pass a JSON array string. "
                        + "Each object must have: name (required), profileUrl (required), "
                        + "source ('LinkedIn'/'GitHub'/'Web'), summary (2–3 sentence profile). "
                        + "Optional: email, phone.",
                        Map.of("candidates_json",
                               "JSON array of candidate objects. Example: "
                               + "[{\"name\":\"John Smith\",\"profileUrl\":\"https://linkedin.com/in/john\","
                               + "\"source\":\"LinkedIn\",\"summary\":\"Senior Java developer...\","
                               + "\"email\":\"john@example.com\"}]")
                )
        );

        RestClient profileFetcher = RestClient.builder()
                .defaultHeader("User-Agent", "Mozilla/5.0 (compatible; ArshezAI/1.0)")
                .build();

        try {
            groqService.agentLoop(systemPrompt, userMessage, tools, MAX_ITERATIONS,
                    (toolName, args) -> dispatchTool(toolName, args, requisitionId, req, profileFetcher));

            log.info("Sourcing agent completed for requisitionId={}", requisitionId);
        } catch (Exception e) {
            log.error("Sourcing agent failed for requisitionId={}: {}", requisitionId, e.getMessage(), e);
            String safeError = e.getMessage() != null
                    ? e.getMessage().replaceAll("[\"\\\\]", " ").substring(0, Math.min(200, e.getMessage().length()))
                    : "unknown";
            auditLogRepository.save(AuditLog.of(
                    "JobRequisition", requisitionId,
                    "SOURCING_FAILED", "agent",
                    "{\"error\":\"" + safeError + "\"}"
            ));
        }
    }

    // ── Tool dispatch ───────────────────────────────────────────────────────────

    private String dispatchTool(String toolName, Map<String, Object> args, Long requisitionId,
                                 JobRequisition req, RestClient profileFetcher) throws Exception {
        return switch (toolName) {
            case "web_search"      -> handleWebSearch(args, requisitionId);
            case "fetch_profile"   -> handleFetchProfile(args, requisitionId, profileFetcher);
            case "save_candidates" -> handleSaveCandidates(args, requisitionId, req);
            default -> throw new IllegalArgumentException("Unknown tool: " + toolName);
        };
    }

    private String handleWebSearch(Map<String, Object> args, Long requisitionId) {
        String query = (String) args.get("query");
        log.info("web_search: query='{}'", query);
        auditLogRepository.save(AuditLog.of(
                "JobRequisition", requisitionId,
                "TOOL_WEB_SEARCH", "agent",
                "{\"query\":\"" + query + "\"}"
        ));

        List<TavilySearchClient.SearchResult> results = tavilyClient.search(query, MAX_SEARCH_RESULTS);
        if (results.isEmpty()) return "No results found for: " + query;

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < results.size(); i++) {
            TavilySearchClient.SearchResult r = results.get(i);
            sb.append(i + 1).append(". ").append(r.title()).append("\n");
            sb.append("   URL: ").append(r.url()).append("\n");
            sb.append("   ").append(truncate(r.content(), 300)).append("\n\n");
        }
        return sb.toString().trim();
    }

    private String handleFetchProfile(Map<String, Object> args, Long requisitionId,
                                       RestClient profileFetcher) {
        String url = (String) args.get("url");
        log.info("fetch_profile: url='{}'", url);
        auditLogRepository.save(AuditLog.of(
                "JobRequisition", requisitionId,
                "TOOL_FETCH_PROFILE", "agent",
                "{\"url\":\"" + url + "\"}"
        ));

        try {
            String raw = profileFetcher.get()
                    .uri(url)
                    .retrieve()
                    .body(String.class);
            return truncate(stripHtml(raw != null ? raw : ""), MAX_PROFILE_CHARS);
        } catch (Exception e) {
            log.warn("Failed to fetch profile {}: {}", url, e.getMessage());
            return "Could not fetch profile at " + url + ": " + e.getMessage();
        }
    }

    private String handleSaveCandidates(Map<String, Object> args, Long requisitionId,
                                         JobRequisition req) throws Exception {
        String candidatesJson = (String) args.get("candidates_json");
        List<Map<String, Object>> rawList = objectMapper.readValue(candidatesJson, new TypeReference<>() {});

        int saved = 0, skipped = 0;
        for (Map<String, Object> raw : rawList) {
            String name  = (String) raw.get("name");
            String email = (String) raw.get("email");

            if (name == null || name.isBlank()) { skipped++; continue; }

            if (email != null && !email.isBlank()
                    && candidateRepository.existsByRequisitionIdAndEmail(requisitionId, email)) {
                log.debug("Skipping duplicate candidate email={} for requisitionId={}", email, requisitionId);
                skipped++;
                continue;
            }

            Candidate c = new Candidate();
            c.setRequisition(req);
            c.setName(name);
            c.setEmail(email);
            c.setPhone((String) raw.get("phone"));
            c.setProfileUrl((String) raw.getOrDefault("profileUrl", ""));
            c.setSource((String) raw.getOrDefault("source", "Web"));
            c.setStatus(CandidateStatus.SOURCED);
            c.setRawProfileJson(objectMapper.writeValueAsString(
                    Map.of("summary", raw.getOrDefault("summary", ""), "source_data", raw)
            ));
            candidateRepository.save(c);
            saved++;
        }

        log.info("save_candidates: saved={} skipped={} for requisitionId={}", saved, skipped, requisitionId);
        auditLogRepository.save(AuditLog.of(
                "JobRequisition", requisitionId,
                "CANDIDATES_SAVED", "agent",
                String.format("{\"saved\":%d,\"skipped\":%d}", saved, skipped)
        ));
        return String.format("Saved %d candidates (%d skipped as duplicates).", saved, skipped);
    }

    // ── Prompt building ─────────────────────────────────────────────────────────

    private String buildSystemPrompt(String requirementsText) {
        return """
                You are an AI sourcing agent for ArshezAI. Find 5 candidate profiles matching the job.

                STRICT PROCESS — follow in order:
                1. Run 2 web_search calls to find candidates (LinkedIn/GitHub).
                2. Run fetch_profile on 2-3 of the most promising URLs.
                3. Call save_candidates ONCE with ALL candidates found so far.
                   Do NOT do more than 2 searches before saving.

                save_candidates JSON format (array of objects):
                [{"name":"...", "profileUrl":"...", "source":"LinkedIn", "summary":"2-3 sentences", "email":null}]

                RULES:
                - Call save_candidates after at most 2 web_search calls — do not delay.
                - If you have 3+ candidates, save immediately.
                - Leave email null if not found — do not skip saving because of missing email.
                - Keep summaries SHORT (1-2 sentences max).

                Job Requisition Details:
                """ + requirementsText;
    }

    private String buildRequirementsText(JobRequisition req) {
        StringBuilder sb = new StringBuilder();
        sb.append("Title: ").append(req.getTitle()).append("\n");
        sb.append("Description: ").append(req.getDescription()).append("\n");

        if (req.getRequirementsJson() != null && !req.getRequirementsJson().isBlank()) {
            try {
                Map<String, Object> reqs = objectMapper.readValue(
                        req.getRequirementsJson(), new TypeReference<>() {});
                Object skills  = reqs.get("skills");
                Object minExp  = reqs.get("minExperienceYears");
                Object location = reqs.get("location");
                Object workMode = reqs.get("workMode");
                if (skills   != null) sb.append("Required Skills: ").append(skills).append("\n");
                if (minExp   != null) sb.append("Min Experience: ").append(minExp).append(" years\n");
                if (location != null) sb.append("Location: ").append(location).append("\n");
                if (workMode != null) sb.append("Work Mode: ").append(workMode).append("\n");
            } catch (Exception e) {
                log.warn("Could not parse requirementsJson for requisitionId={}", req.getId());
            }
        }
        return sb.toString();
    }

    // ── Utilities ───────────────────────────────────────────────────────────────

    private String stripHtml(String html) {
        return html
                .replaceAll("(?is)<script[^>]*>.*?</script>", " ")
                .replaceAll("(?is)<style[^>]*>.*?</style>", " ")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("&nbsp;", " ")
                .replaceAll("&amp;", "&")
                .replaceAll("&lt;", "<")
                .replaceAll("&gt;", ">")
                .replaceAll("\\s{2,}", " ")
                .trim();
    }

    private String truncate(String text, int maxChars) {
        if (text == null) return "";
        return text.length() <= maxChars ? text : text.substring(0, maxChars) + "…";
    }
}
