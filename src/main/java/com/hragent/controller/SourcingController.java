package com.hragent.controller;

import com.hragent.agent.SourcingAgent;
import com.hragent.dto.ApiResponse;
import com.hragent.dto.candidate.CandidateResponse;
import com.hragent.dto.sourcing.SourcingStatusResponse;
import com.hragent.exception.HrAgentException;
import com.hragent.model.Candidate;
import com.hragent.model.JobRequisition;
import com.hragent.model.enums.CandidateStatus;
import com.hragent.repository.CandidateRepository;
import com.hragent.repository.JobRequisitionRepository;
import com.hragent.service.GradingService;
import com.hragent.service.OutreachService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/requisitions/{id}")
@RequiredArgsConstructor
public class SourcingController {

    private static final String TEST_EMAIL = "shabazamin20@gmail.com";
    private static final String TEST_NAME  = "Shabaz Amin";

    private final SourcingAgent sourcingAgent;
    private final GradingService gradingService;
    private final CandidateRepository candidateRepository;
    private final JobRequisitionRepository requisitionRepository;
    private final OutreachService outreachService;

    /**
     * Kick off AI candidate sourcing asynchronously.
     * Returns 202 Accepted immediately; client polls /sourcing-status.
     */
    @PostMapping("/source")
    public ResponseEntity<ApiResponse<Map<String, String>>> triggerSourcing(
            @PathVariable Long id, Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();

        verifyOwner(recruiterId, id);

        log.info("Sourcing triggered: requisitionId={} recruiterId={}", id, recruiterId);

        // Inject test candidate and send outreach immediately (dev/demo convenience)
        injectTestCandidateAndSendOutreach(id, recruiterId);

        sourcingAgent.sourceForRequisition(id);   // fires asynchronously

        return ResponseEntity
                .accepted()
                .location(URI.create("/api/requisitions/" + id + "/sourcing-status"))
                .body(ApiResponse.ok(Map.of(
                        "message", "Sourcing started",
                        "statusUrl", "/api/requisitions/" + id + "/sourcing-status"
                )));
    }

    /**
     * Returns counts per candidate status — used to poll for sourcing progress.
     */
    @GetMapping("/sourcing-status")
    public ResponseEntity<ApiResponse<SourcingStatusResponse>> getSourcingStatus(
            @PathVariable Long id, Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        verifyOwner(recruiterId, id);

        long total    = candidateRepository.countByRequisitionId(id);
        long sourced  = candidateRepository.countByRequisitionIdAndStatus(id, CandidateStatus.SOURCED);
        long approved = candidateRepository.countByRequisitionIdAndStatus(id, CandidateStatus.APPROVED);
        long contacted= candidateRepository.countByRequisitionIdAndStatus(id, CandidateStatus.CONTACTED);
        long scheduled= candidateRepository.countByRequisitionIdAndStatus(id, CandidateStatus.SCHEDULED);
        long rejected = candidateRepository.countByRequisitionIdAndStatus(id, CandidateStatus.REJECTED);
        long declined = candidateRepository.countByRequisitionIdAndStatus(id, CandidateStatus.DECLINED);

        return ResponseEntity.ok(ApiResponse.ok(new SourcingStatusResponse(
                id, total, sourced, approved, contacted, scheduled, rejected, declined,
                sourced > 0
        )));
    }

    /**
     * Fetches the candidate list for a requisition.
     * Sorted by grade score descending (ungraded candidates at the end).
     */
    @GetMapping("/candidates")
    public ResponseEntity<ApiResponse<List<CandidateResponse>>> getCandidates(
            @PathVariable Long id, Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        verifyOwner(recruiterId, id);

        List<CandidateResponse> candidates = candidateRepository
                .findByRequisitionIdOrderByGradeScoreDesc(id)
                .stream()
                .map(CandidateResponse::from)
                .toList();

        return ResponseEntity.ok(ApiResponse.ok(candidates));
    }

    /**
     * Grades all SOURCED candidates synchronously (runs in the HTTP thread).
     * For large sets, consider making this @Async too.
     */
    @PostMapping("/grade-all")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> gradeAll(
            @PathVariable Long id, Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        verifyOwner(recruiterId, id);

        List<Candidate> toGrade = candidateRepository.findByRequisitionIdAndStatus(id, CandidateStatus.SOURCED);
        log.info("Grade-all triggered: requisitionId={} count={}", id, toGrade.size());

        int graded = 0;
        int failed = 0;
        for (Candidate c : toGrade) {
            try {
                gradingService.gradeCandidate(c.getId());
                graded++;
            } catch (Exception e) {
                log.error("Grading failed for candidateId={}: {}", c.getId(), e.getMessage());
                failed++;
            }
        }

        return ResponseEntity.ok(ApiResponse.ok(Map.of("graded", graded, "failed", failed)));
    }

    /**
     * Update the status of a single candidate (approve / reject / etc.).
     */
    @PatchMapping("/candidates/{candidateId}/status")
    public ResponseEntity<ApiResponse<CandidateResponse>> updateCandidateStatus(
            @PathVariable Long id,
            @PathVariable Long candidateId,
            @RequestBody Map<String, String> body,
            Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        verifyOwner(recruiterId, id);

        Candidate candidate = candidateRepository.findById(candidateId)
                .filter(c -> c.getRequisition().getId().equals(id))
                .orElseThrow(() -> HrAgentException.notFound("Candidate", candidateId));

        String newStatus = body.get("status");
        if (newStatus == null) throw HrAgentException.badRequest("Missing 'status' field");

        try {
            candidate.setStatus(CandidateStatus.valueOf(newStatus.toUpperCase()));
        } catch (IllegalArgumentException e) {
            throw HrAgentException.badRequest("Invalid status: " + newStatus);
        }
        candidateRepository.save(candidate);

        log.info("Candidate status updated: candidateId={} status={}", candidateId, newStatus);
        return ResponseEntity.ok(ApiResponse.ok(CandidateResponse.from(candidate)));
    }

    // ── Test candidate injection ────────────────────────────────────────────────

    private void injectTestCandidateAndSendOutreach(Long requisitionId, Long recruiterId) {
        if (candidateRepository.existsByRequisitionIdAndEmail(requisitionId, TEST_EMAIL)) {
            log.info("Test candidate already exists for requisitionId={}, skipping injection", requisitionId);
            return;
        }
        JobRequisition req = requisitionRepository.findById(requisitionId).orElseThrow();

        Candidate test = new Candidate();
        test.setRequisition(req);
        test.setName(TEST_NAME);
        test.setEmail(TEST_EMAIL);
        test.setSource("Test");
        test.setProfileUrl("https://linkedin.com/in/shabazamin");
        test.setStatus(CandidateStatus.APPROVED);
        test.setRawProfileJson("{\"summary\":\"Full-stack developer with experience in Java, Spring Boot and React. Test candidate injected for end-to-end flow validation.\"}");
        Candidate saved = candidateRepository.save(test);

        log.info("Test candidate injected: candidateId={} email={}", saved.getId(), TEST_EMAIL);

        try {
            outreachService.sendOutreach(saved.getId(), recruiterId);
            log.info("Test outreach email sent to {}", TEST_EMAIL);
        } catch (Exception e) {
            log.warn("Test outreach email failed (candidate still saved): {}", e.getMessage());
        }
    }

    // ── IDOR guard ──────────────────────────────────────────────────────────────

    private void verifyOwner(Long recruiterId, Long requisitionId) {
        requisitionRepository.findById(requisitionId)
                .filter(r -> r.getRecruiter().getId().equals(recruiterId))
                .orElseThrow(() -> HrAgentException.notFound("Requisition", requisitionId));
    }
}
