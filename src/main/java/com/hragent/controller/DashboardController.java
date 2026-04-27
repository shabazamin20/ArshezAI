package com.hragent.controller;

import com.hragent.dto.ApiResponse;
import com.hragent.dto.candidate.CandidateResponse;
import com.hragent.dto.conversation.ConversationTranscriptResponse;
import com.hragent.dto.interview.InterviewResponse;
import com.hragent.model.AuditLog;
import com.hragent.model.Candidate;
import com.hragent.model.Conversation;
import com.hragent.model.ConversationTurn;
import com.hragent.model.enums.InterviewStatus;
import com.hragent.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Recruiter-facing endpoints that power the Phase 7 dashboard pages:
 *
 *   GET /api/dashboard/pipeline          — all candidates grouped by status (Kanban)
 *   GET /api/dashboard/interviews        — upcoming CONFIRMED interviews (Calendar view)
 *   GET /api/audit-log                   — paginated, filterable audit log
 *   GET /api/candidates/{id}/conversation — voice conversation transcript
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class DashboardController {

    private final CandidateRepository    candidateRepository;
    private final InterviewRepository    interviewRepository;
    private final AuditLogRepository     auditLogRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationTurnRepository turnRepository;
    private final JobRequisitionRepository   requisitionRepository;

    // ── GET /api/dashboard/pipeline ────────────────────────────────────────────

    /**
     * Returns all candidates for the recruiter's requisitions, grouped by status.
     * Used by the Kanban pipeline view.
     *
     * Response shape: { "SOURCED": [...], "APPROVED": [...], "CONTACTED": [...], ... }
     */
    @GetMapping("/api/dashboard/pipeline")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<Map<String, List<CandidateResponse>>>> getPipeline(
            Authentication auth) {

        Long recruiterId = (Long) auth.getPrincipal();
        List<Candidate> all = candidateRepository.findByRecruiterId(recruiterId);

        Map<String, List<CandidateResponse>> grouped = all.stream()
                .collect(Collectors.groupingBy(
                        c -> c.getStatus().name(),
                        Collectors.mapping(CandidateResponse::from, Collectors.toList())
                ));

        // Ensure all status keys are present even when empty
        for (String status : List.of("SOURCED", "APPROVED", "CONTACTED", "SCHEDULED", "REJECTED", "DECLINED")) {
            grouped.putIfAbsent(status, List.of());
        }

        return ResponseEntity.ok(ApiResponse.ok(grouped));
    }

    // ── GET /api/dashboard/interviews ──────────────────────────────────────────

    /**
     * Returns all CONFIRMED interviews for the recruiter, sorted by slot start.
     * Used by the calendar week view.
     */
    @GetMapping("/api/dashboard/interviews")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<InterviewResponse>>> getInterviews(
            Authentication auth) {

        Long recruiterId = (Long) auth.getPrincipal();
        List<InterviewResponse> interviews = interviewRepository
                .findConfirmedByRecruiterId(recruiterId)
                .stream()
                .map(InterviewResponse::from)
                .toList();

        return ResponseEntity.ok(ApiResponse.ok(interviews));
    }

    // ── GET /api/audit-log ─────────────────────────────────────────────────────

    /**
     * Returns a paginated, filterable view of the audit log.
     *
     * @param entityType optional filter (e.g. "Candidate", "JobRequisition")
     * @param action     optional partial-match filter (e.g. "TOOL_", "TOKEN_")
     * @param page       0-based page number
     * @param size       page size (max 200)
     */
    @GetMapping("/api/audit-log")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAuditLog(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "50") int size,
            Authentication auth) {

        size = Math.min(size, 200);
        Pageable pageable = PageRequest.of(page, size);

        Page<AuditLog> result;
        boolean hasType   = entityType != null && !entityType.isBlank();
        boolean hasAction = action     != null && !action.isBlank();

        if (hasType && hasAction) {
            result = auditLogRepository
                    .findByEntityTypeAndActionContainingIgnoreCaseOrderByCreatedAtDesc(
                            entityType, action, pageable);
        } else if (hasType) {
            result = auditLogRepository
                    .findByEntityTypeOrderByCreatedAtDesc(entityType, pageable);
        } else if (hasAction) {
            result = auditLogRepository
                    .findByActionContainingIgnoreCaseOrderByCreatedAtDesc(action, pageable);
        } else {
            result = auditLogRepository.findAllByOrderByCreatedAtDesc(pageable);
        }

        Map<String, Object> body = Map.of(
                "content",       result.getContent(),
                "totalElements", result.getTotalElements(),
                "totalPages",    result.getTotalPages(),
                "page",          result.getNumber(),
                "size",          result.getSize()
        );

        return ResponseEntity.ok(ApiResponse.ok(body));
    }

    // ── GET /api/candidates/{id}/conversation ──────────────────────────────────

    /**
     * Returns the most recent voice conversation transcript for a candidate.
     * Used by the recruiter to review what was said during scheduling.
     *
     * IDOR protection: verifies the candidate belongs to the authenticated recruiter.
     */
    @GetMapping("/api/candidates/{id}/conversation")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<ConversationTranscriptResponse>> getConversation(
            @PathVariable Long id, Authentication auth) {

        Long recruiterId = (Long) auth.getPrincipal();

        Candidate candidate = candidateRepository.findById(id).orElse(null);
        if (candidate == null
                || !candidate.getRequisition().getRecruiter().getId().equals(recruiterId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("Candidate not found."));
        }

        Optional<Conversation> convOpt =
                conversationRepository.findTopByCandidateIdOrderByStartedAtDesc(id);

        if (convOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("No conversation found for this candidate."));
        }

        Conversation conv = convOpt.get();
        List<ConversationTurn> turns =
                turnRepository.findByConversationIdOrderByTurnIndex(conv.getId());

        return ResponseEntity.ok(ApiResponse.ok(
                ConversationTranscriptResponse.from(conv, turns)));
    }
}
