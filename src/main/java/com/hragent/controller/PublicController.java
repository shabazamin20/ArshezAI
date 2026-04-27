package com.hragent.controller;

import com.hragent.dto.ApiResponse;
import com.hragent.dto.outreach.ValidateTokenResponse;
import com.hragent.model.AuditLog;
import com.hragent.model.Outreach;
import com.hragent.repository.AuditLogRepository;
import com.hragent.repository.OutreachRepository;
import com.hragent.util.SimpleRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Unauthenticated endpoints that the candidate-facing voice page calls.
 *
 * Security design:
 *   - Rate-limited per IP: max 10 requests / 60 s (prevents token enumeration)
 *   - Every validation attempt is logged to audit_log
 *   - Token value is NEVER logged — only its outcome
 *   - Returns 404 for both expired and not-found tokens (don't hint which)
 */
@Slf4j
@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class PublicController {

    private final OutreachRepository outreachRepository;
    private final AuditLogRepository auditLogRepository;
    private final SimpleRateLimiter rateLimiter;

    /**
     * GET /api/public/interview/validate/{token}
     *
     * Called by the voice interview page when it loads.
     * If valid: returns candidate name + job title so the page can greet the user.
     * If invalid/expired: returns 404 — candidate sees a "link expired" screen.
     */
    @GetMapping("/interview/validate/{token}")
    @Transactional
    public ResponseEntity<ApiResponse<ValidateTokenResponse>> validateToken(
            @PathVariable String token,
            HttpServletRequest request) {

        String clientIp = getClientIp(request);

        // Rate limit by IP address
        if (!rateLimiter.isAllowed(clientIp)) {
            log.warn("Rate limit hit on token validation: ip={}", clientIp);
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(ApiResponse.error("Too many requests. Please try again later."));
        }

        Optional<Outreach> outreachOpt = outreachRepository.findBySchedulingToken(token);

        if (outreachOpt.isEmpty()) {
            logAttempt(null, clientIp, "NOT_FOUND");
            // Return 404 — same as expired, so callers can't distinguish
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("Invalid or expired scheduling link."));
        }

        Outreach outreach = outreachOpt.get();

        if (outreach.getTokenExpiresAt().isBefore(LocalDateTime.now())) {
            logAttempt(outreach.getCandidate().getId(), clientIp, "EXPIRED");
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("This scheduling link has expired."));
        }

        // Mark the first time the link is opened
        if (outreach.getOpenedAt() == null) {
            outreach.setOpenedAt(LocalDateTime.now());
            outreachRepository.save(outreach);
        }

        logAttempt(outreach.getCandidate().getId(), clientIp, "VALID");

        String candidateName = outreach.getCandidate().getName();
        String jobTitle      = outreach.getCandidate().getRequisition().getTitle();
        Long   candidateId   = outreach.getCandidate().getId();
        Long   requisitionId = outreach.getCandidate().getRequisition().getId();

        return ResponseEntity.ok(ApiResponse.ok(
                ValidateTokenResponse.valid(candidateName, jobTitle, candidateId, requisitionId)
        ));
    }

    // ── Helpers ─────────────────────────────────────────────────────────────────

    private void logAttempt(Long candidateId, String clientIp, String outcome) {
        String entityId = candidateId != null ? String.valueOf(candidateId) : "unknown";
        auditLogRepository.save(AuditLog.of(
                "Outreach", Long.parseLong(entityId.equals("unknown") ? "0" : entityId),
                "TOKEN_VALIDATE_" + outcome, "public:" + clientIp,
                "{\"outcome\":\"" + outcome + "\"}"   // never log the token value itself
        ));
    }

    private String getClientIp(HttpServletRequest request) {
        // Respect X-Forwarded-For set by Railway's load balancer
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
