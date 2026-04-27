package com.hragent.service;

import com.anthropic.models.messages.MessageParam;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hragent.config.ClaudeConfig;
import com.hragent.exception.HrAgentException;
import com.hragent.model.Candidate;
import com.hragent.model.JobRequisition;
import com.hragent.repository.CandidateRepository;
import com.hragent.repository.JobRequisitionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Grades a candidate against a job requisition using Claude Haiku (single-shot, no tool loop).
 *
 * Output is a JSON object:
 *   { "score": 0-100, "strengths": [...], "concerns": [...], "recommendation": "..." }
 *
 * Results are saved to candidate.grade_score and candidate.grade_reasoning.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GradingService {

    private final AnthropicClientWrapper claudeWrapper;
    private final CandidateRepository candidateRepository;
    private final JobRequisitionRepository requisitionRepository;
    private final ObjectMapper objectMapper;
    private final ClaudeConfig claudeConfig;

    private static final String SYSTEM_PROMPT = """
            You are an expert technical recruiter evaluating a candidate against a job requisition.
            Respond with ONLY a JSON object — no explanation, no markdown, no code fences.

            JSON format:
            {
              "score": <integer 0-100>,
              "strengths": ["<strength 1>", "<strength 2>"],
              "concerns": ["<concern 1>", "<concern 2>"],
              "recommendation": "<one sentence summary>"
            }

            Scoring guide:
              90-100: Exceptional match — exceeds all requirements
              70-89:  Strong match — meets most requirements, minor gaps
              50-69:  Partial match — meets some requirements, notable gaps
              30-49:  Weak match — significant gaps in key areas
              0-29:   Poor match — does not meet minimum requirements
            """;

    @Transactional
    public void gradeCandidate(Long candidateId) {
        Candidate candidate = candidateRepository.findById(candidateId)
                .orElseThrow(() -> HrAgentException.notFound("Candidate", candidateId));

        JobRequisition req = candidate.getRequisition();
        String requirementsText = buildRequirementsText(req);
        String candidateText = buildCandidateText(candidate);

        String userPrompt = "Job Requisition:\n" + requirementsText
                + "\n\nCandidate Profile:\n" + candidateText
                + "\n\nEvaluate this candidate and respond with the JSON grading object.";

        List<MessageParam> messages = List.of(
                MessageParam.builder()
                        .role(MessageParam.Role.USER)
                        .content(userPrompt)
                        .build()
        );

        log.debug("Grading candidateId={} against requisitionId={}", candidateId, req.getId());

        String rawJson = claudeWrapper.chat(SYSTEM_PROMPT, messages, claudeConfig.getHaikuModel());

        parseAndSave(candidate, rawJson, candidateId);
    }

    // ── Grading helpers ─────────────────────────────────────────────────────────

    private void parseAndSave(Candidate candidate, String rawJson, Long candidateId) {
        try {
            // Strip any accidental markdown fences before parsing
            String json = rawJson.trim()
                    .replaceAll("^```json", "")
                    .replaceAll("^```", "")
                    .replaceAll("```$", "")
                    .trim();

            Map<String, Object> result = objectMapper.readValue(json, new TypeReference<>() {});

            Integer score = null;
            Object rawScore = result.get("score");
            if (rawScore instanceof Integer i) {
                score = i;
            } else if (rawScore instanceof Number n) {
                score = n.intValue();
            }

            // Store full grading JSON as the reasoning column
            candidate.setGradeScore(score);
            candidate.setGradeReasoning(json);
            candidateRepository.save(candidate);

            log.info("Graded candidateId={} score={}", candidateId, score);
        } catch (Exception e) {
            log.error("Failed to parse grading response for candidateId={}: {}", candidateId, e.getMessage());
            // Save raw response so the recruiter can see what Claude returned
            candidate.setGradeReasoning("PARSE_ERROR: " + rawJson);
            candidateRepository.save(candidate);
        }
    }

    private String buildRequirementsText(JobRequisition req) {
        StringBuilder sb = new StringBuilder();
        sb.append("Title: ").append(req.getTitle()).append("\n");
        sb.append("Description: ").append(req.getDescription()).append("\n");

        if (req.getRequirementsJson() != null && !req.getRequirementsJson().isBlank()) {
            try {
                Map<String, Object> reqs = objectMapper.readValue(
                        req.getRequirementsJson(), new TypeReference<>() {});
                if (reqs.get("skills") != null)
                    sb.append("Required Skills: ").append(reqs.get("skills")).append("\n");
                if (reqs.get("minExperienceYears") != null)
                    sb.append("Min Experience: ").append(reqs.get("minExperienceYears")).append(" years\n");
                if (reqs.get("location") != null)
                    sb.append("Location: ").append(reqs.get("location")).append("\n");
                if (reqs.get("workMode") != null)
                    sb.append("Work Mode: ").append(reqs.get("workMode")).append("\n");
            } catch (Exception ignored) {}
        }
        return sb.toString();
    }

    private String buildCandidateText(Candidate candidate) {
        StringBuilder sb = new StringBuilder();
        sb.append("Name: ").append(candidate.getName()).append("\n");
        if (candidate.getProfileUrl() != null)
            sb.append("Profile: ").append(candidate.getProfileUrl()).append("\n");
        if (candidate.getSource() != null)
            sb.append("Source: ").append(candidate.getSource()).append("\n");
        if (candidate.getRawProfileJson() != null && !candidate.getRawProfileJson().isBlank()) {
            try {
                Map<String, Object> raw = objectMapper.readValue(
                        candidate.getRawProfileJson(), new TypeReference<>() {});
                Object summary = raw.get("summary");
                if (summary != null)
                    sb.append("Summary: ").append(summary).append("\n");
            } catch (Exception ignored) {
                sb.append("Raw Data: ").append(candidate.getRawProfileJson(), 0,
                        Math.min(500, candidate.getRawProfileJson().length())).append("\n");
            }
        }
        return sb.toString();
    }
}
