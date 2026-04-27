package com.hragent.controller;

import com.hragent.agent.VoiceAgent;
import com.hragent.dto.ApiResponse;
import com.hragent.dto.voice.VoiceStartResponse;
import com.hragent.dto.voice.VoiceTurnRequest;
import com.hragent.dto.voice.VoiceTurnResponse;
import com.hragent.model.*;
import com.hragent.model.enums.ConversationOutcome;
import com.hragent.repository.*;
import com.hragent.util.SimpleRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Public (no JWT) endpoints for the candidate-facing voice interview page.
 *
 * Both endpoints are rate-limited using SimpleRateLimiter (keyed by conversationId or IP).
 * Token validation is performed by looking up the Outreach row — same as PublicController.
 *
 * POST /api/public/voice/start/{token}
 *   → Validates the scheduling token, creates a Conversation, returns the opening greeting.
 *
 * POST /api/public/voice/turn
 *   → Accepts one user utterance, runs the VoiceAgent, persists turns, returns Claude's reply.
 */
@Slf4j
@RestController
@RequestMapping("/api/public/voice")
@RequiredArgsConstructor
public class VoiceConversationController {

    private final OutreachRepository     outreachRepository;
    private final ConversationRepository conversationRepository;
    private final CandidateRepository    candidateRepository;
    private final VoiceAgent             voiceAgent;
    private final SimpleRateLimiter      rateLimiter;

    // ── POST /api/public/voice/start/{token} ───────────────────────────────────

    @PostMapping("/start/{token}")
    @Transactional
    public ResponseEntity<ApiResponse<VoiceStartResponse>> start(
            @PathVariable String token,
            @RequestParam(defaultValue = "en") String lang,
            HttpServletRequest request) {

        String clientIp = getClientIp(request);
        if (!rateLimiter.isAllowed("voice:ip:" + clientIp)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(ApiResponse.error("Too many requests. Please wait a moment."));
        }

        // Validate token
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

        // Create conversation — one per token (reuse if already exists and IN_PROGRESS)
        Conversation conv = conversationRepository
                .findTopByCandidateIdOrderByStartedAtDesc(candidate.getId())
                .filter(c -> c.getOutcome() == ConversationOutcome.IN_PROGRESS)
                .orElseGet(() -> {
                    Conversation c = new Conversation();
                    c.setCandidate(candidate);
                    c.setStartedAt(LocalDateTime.now());
                    c.setOutcome(ConversationOutcome.IN_PROGRESS);
                    return conversationRepository.save(c);
                });

        log.info("Voice conversation started: conversationId={} candidateId={}", conv.getId(), candidate.getId());

        String jobTitle       = candidate.getRequisition().getTitle();
        String jobDescription = candidate.getRequisition().getDescription();

        String greeting = voiceAgent.start(
                conv.getId(), candidate.getName(), jobTitle, jobDescription, lang);

        return ResponseEntity.ok(ApiResponse.ok(
                new VoiceStartResponse(conv.getId(), greeting)));
    }

    // ── POST /api/public/voice/turn ────────────────────────────────────────────

    @PostMapping("/turn")
    @Transactional
    public ResponseEntity<ApiResponse<VoiceTurnResponse>> turn(
            @Valid @RequestBody VoiceTurnRequest body,
            HttpServletRequest request) {

        String rateKey = "voice:conv:" + body.conversationId();

        if (!rateLimiter.isAllowed(rateKey)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(ApiResponse.error("Too many requests for this conversation."));
        }

        // Load conversation
        Conversation conversation = conversationRepository.findById(body.conversationId())
                .orElse(null);
        if (conversation == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("Conversation not found."));
        }
        if (conversation.getOutcome() != ConversationOutcome.IN_PROGRESS) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("This conversation has already ended."));
        }

        Candidate candidate = conversation.getCandidate();

        // Load recruiter ID through the requisition chain
        Long recruiterId = candidate.getRequisition().getRecruiter().getId();

        log.info("Voice turn: conversationId={} candidateId={} textLen={}",
                body.conversationId(), candidate.getId(), body.userText().length());

        String lang = body.lang() != null ? body.lang() : "en";

        VoiceAgent.AgentResult result = voiceAgent.turn(
                body.conversationId(),
                body.userText(),
                candidate,
                conversation,
                recruiterId,
                lang
        );

        VoiceTurnResponse response = new VoiceTurnResponse(
                result.replyText(),
                result.conversationEnded(),
                result.endReason(),
                result.meetingLink(),
                result.scheduledAt(),
                result.slots()
        );

        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    // ── Helper ─────────────────────────────────────────────────────────────────

    private String getClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
