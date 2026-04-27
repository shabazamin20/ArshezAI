package com.hragent.controller;

import com.hragent.agent.VoiceAgent;
import com.hragent.dto.ApiResponse;
import com.hragent.dto.voice.VoiceStartResponse;
import com.hragent.model.*;
import com.hragent.model.enums.CandidateStatus;
import com.hragent.model.enums.ConversationOutcome;
import com.hragent.model.enums.InterviewStatus;
import com.hragent.repository.*;
import com.hragent.util.SimpleRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Allows a candidate to reschedule their interview using the same scheduling token.
 *
 * The reschedule link can be included in the Google Calendar invite description.
 * It reuses the original scheduling token — no new email is needed.
 *
 * POST /api/public/reschedule/start/{token}
 *   1. Validates the token (same as voice/start).
 *   2. Cancels the candidate's existing CONFIRMED interview.
 *   3. Resets candidate status to CONTACTED.
 *   4. Creates a fresh Conversation in IN_PROGRESS.
 *   5. Runs VoiceAgent.start() to generate a rescheduling-aware greeting.
 *   6. Returns the same VoiceStartResponse shape as voice/start.
 *
 * The frontend reuses the same VoiceInterview page — once it has a conversationId
 * it calls /api/public/voice/turn for subsequent turns.
 */
@Slf4j
@RestController
@RequestMapping("/api/public/reschedule")
@RequiredArgsConstructor
public class RescheduleController {

    private final OutreachRepository     outreachRepository;
    private final ConversationRepository conversationRepository;
    private final CandidateRepository    candidateRepository;
    private final InterviewRepository    interviewRepository;
    private final VoiceAgent             voiceAgent;
    private final SimpleRateLimiter      rateLimiter;

    @PostMapping("/start/{token}")
    @Transactional
    public ResponseEntity<ApiResponse<VoiceStartResponse>> startReschedule(
            @PathVariable String token,
            @RequestParam(defaultValue = "en") String lang,
            HttpServletRequest request) {

        String clientIp = getClientIp(request);
        if (!rateLimiter.isAllowed("reschedule:ip:" + clientIp)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(ApiResponse.error("Too many requests. Please wait a moment."));
        }

        // Validate token (same logic as PublicController)
        Optional<Outreach> outreachOpt = outreachRepository.findBySchedulingToken(token);
        if (outreachOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("Invalid or expired scheduling link."));
        }

        Outreach outreach = outreachOpt.get();
        if (outreach.getTokenExpiresAt().isBefore(LocalDateTime.now())) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("This scheduling link has expired."));
        }

        Candidate candidate = outreach.getCandidate();

        // Cancel existing CONFIRMED interview, if any
        interviewRepository.findByCandidateId(candidate.getId())
                .filter(i -> i.getStatus() == InterviewStatus.CONFIRMED)
                .ifPresent(i -> {
                    i.setStatus(InterviewStatus.CANCELLED);
                    interviewRepository.save(i);
                    log.info("Interview {} cancelled for reschedule: candidateId={}", i.getId(), candidate.getId());
                });

        // Reset candidate status so the pipeline reflects the change
        candidate.setStatus(CandidateStatus.CONTACTED);
        candidateRepository.save(candidate);

        // End any existing IN_PROGRESS conversation
        conversationRepository
                .findTopByCandidateIdOrderByStartedAtDesc(candidate.getId())
                .filter(c -> c.getOutcome() == ConversationOutcome.IN_PROGRESS)
                .ifPresent(c -> {
                    c.setOutcome(ConversationOutcome.ABANDONED);
                    c.setEndedAt(LocalDateTime.now());
                    conversationRepository.save(c);
                });

        // Create a fresh conversation
        Conversation conv = new Conversation();
        conv.setCandidate(candidate);
        conv.setStartedAt(LocalDateTime.now());
        conv.setOutcome(ConversationOutcome.IN_PROGRESS);
        conversationRepository.save(conv);

        log.info("Reschedule conversation started: conversationId={} candidateId={}",
                conv.getId(), candidate.getId());

        String jobTitle       = candidate.getRequisition().getTitle();
        String jobDescription = candidate.getRequisition().getDescription();

        // Use a rescheduling-aware greeting variant
        String greeting = voiceAgent.startReschedule(
                conv.getId(), candidate.getName(), jobTitle, jobDescription, lang);

        return ResponseEntity.ok(ApiResponse.ok(
                new VoiceStartResponse(conv.getId(), greeting)));
    }

    private String getClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        return request.getRemoteAddr();
    }
}
