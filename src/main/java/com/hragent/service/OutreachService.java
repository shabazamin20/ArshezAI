package com.hragent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hragent.exception.HrAgentException;
import com.hragent.model.AuditLog;
import com.hragent.model.Candidate;
import com.hragent.model.JobRequisition;
import com.hragent.model.Outreach;
import com.hragent.model.Recruiter;
import com.hragent.model.enums.CandidateStatus;
import com.hragent.repository.AuditLogRepository;
import com.hragent.repository.CandidateRepository;
import com.hragent.repository.OutreachRepository;
import com.hragent.repository.RecruiterRepository;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Handles candidate outreach: generates a unique scheduling token, writes a
 * personalised email with Groq, sends it via SMTP, and records the outreach row.
 *
 * Security contract:
 *   - The scheduling_token is the only credential a candidate has.
 *   - We NEVER log the token value — only its existence.
 *   - Token is a v4 UUID (122 bits of entropy) stored with a 7-day expiry.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OutreachService {

    private final GroqChatService groqService;
    private final JavaMailSender mailSender;
    private final CandidateRepository candidateRepository;
    private final OutreachRepository outreachRepository;
    private final RecruiterRepository recruiterRepository;
    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    @Value("${spring.mail.username:noreply@arshezai.com}")
    private String fromEmail;

    private static final String EMAIL_SYSTEM_PROMPT = """
            You are an expert recruiter writing a brief, warm outreach email to a potential candidate.

            RULES:
            - Exactly 3 short paragraphs (2-3 sentences each)
            - Conversational, genuine, not corporate-sounding
            - Paragraph 1: personalised intro — mention the role and why you noticed them
            - Paragraph 2: 1-2 specific things about the role that make it interesting
            - Paragraph 3: clear call-to-action — end with: "Click the link below to schedule a quick chat at a time that works for you."
            - Do NOT include a subject line, greeting, or sign-off — those are added separately
            - Do NOT include the actual link — it will be appended automatically
            - Plain text only, no markdown, no bullet points
            """;

    // ── Public API ──────────────────────────────────────────────────────────────

    /**
     * Send outreach to a single APPROVED candidate.
     * Idempotent: if outreach was already sent, throws a 409 conflict.
     */
    @Transactional
    public void sendOutreach(Long candidateId, Long recruiterId) {
        Candidate candidate = candidateRepository.findById(candidateId)
                .orElseThrow(() -> HrAgentException.notFound("Candidate", candidateId));

        if (candidate.getEmail() == null || candidate.getEmail().isBlank()) {
            throw HrAgentException.badRequest("Candidate has no email address");
        }
        if (candidate.getStatus() != CandidateStatus.APPROVED) {
            throw HrAgentException.badRequest("Candidate must be APPROVED before sending outreach");
        }
        if (outreachRepository.existsByCandidateId(candidateId)) {
            throw HrAgentException.conflict("Outreach already sent to this candidate");
        }

        Recruiter recruiter = recruiterRepository.findById(recruiterId)
                .orElseThrow(() -> HrAgentException.notFound("Recruiter not found"));

        JobRequisition req = candidate.getRequisition();

        // Generate and store the scheduling token BEFORE sending email
        // (so we never send an email without a persisted token)
        String token = UUID.randomUUID().toString();
        Outreach outreach = new Outreach();
        outreach.setCandidate(candidate);
        outreach.setSchedulingToken(token);
        outreach.setTokenExpiresAt(LocalDateTime.now().plusDays(7));
        outreachRepository.save(outreach);  // saved here — email send is best-effort

        // Generate personalised email body with Claude
        String emailBody = generateEmailBody(candidate, req, recruiter);
        String schedulingLink = appBaseUrl + "/interview/" + token;

        // Send via SMTP — non-fatal: token is already persisted, candidate can still use the link
        try {
            sendEmail(
                    candidate.getEmail(),
                    "Interview Opportunity: " + req.getTitle(),
                    buildHtmlEmail(candidate.getName(), recruiter.getName(), emailBody, schedulingLink, req.getTitle())
            );
            outreach.setEmailSentAt(LocalDateTime.now());
        } catch (Exception mailEx) {
            log.error("Failed to send outreach email to {} (token still valid): {}",
                    candidate.getEmail(), mailEx.getMessage());
        }

        // Persist sent timestamp + update candidate status
        outreachRepository.save(outreach);

        candidate.setStatus(CandidateStatus.CONTACTED);
        candidateRepository.save(candidate);

        // Audit — log that outreach was sent, but NOT the token value
        auditLogRepository.save(AuditLog.of(
                "Candidate", candidateId,
                "OUTREACH_SENT", "recruiter:" + recruiterId,
                String.format("{\"email\":\"%s\",\"requisitionId\":%d}", candidate.getEmail(), req.getId())
        ));

        log.info("Outreach sent: candidateId={} email={} requisitionId={}",
                candidateId, candidate.getEmail(), req.getId());
    }

    /**
     * Send outreach to all APPROVED candidates in a requisition.
     * Skips candidates with no email or already contacted.
     */
    @Transactional
    public Map<String, Integer> sendAllApproved(Long requisitionId, Long recruiterId) {
        List<Candidate> approved = candidateRepository.findByRequisitionIdAndStatus(
                requisitionId, CandidateStatus.APPROVED);

        int sent = 0, skipped = 0, failed = 0;
        for (Candidate c : approved) {
            if (c.getEmail() == null || c.getEmail().isBlank()
                    || outreachRepository.existsByCandidateId(c.getId())) {
                skipped++;
                continue;
            }
            try {
                sendOutreach(c.getId(), recruiterId);
                sent++;
            } catch (Exception e) {
                log.error("Failed to send outreach to candidateId={}: {}", c.getId(), e.getMessage());
                failed++;
            }
        }

        log.info("Bulk outreach: requisitionId={} sent={} skipped={} failed={}",
                requisitionId, sent, skipped, failed);
        return Map.of("sent", sent, "skipped", skipped, "failed", failed);
    }

    // ── Private helpers ─────────────────────────────────────────────────────────

    private String generateEmailBody(Candidate candidate, JobRequisition req, Recruiter recruiter) {
        String requirements = extractRequirementsSummary(req);
        String userMessage = String.format(
                "Write a personalised outreach email body for:\n"
                + "Candidate name: %s\n"
                + "Role: %s\n"
                + "Job description: %s\n"
                + "Requirements: %s\n"
                + "Recruiter name: %s",
                candidate.getName(),
                req.getTitle(),
                req.getDescription(),
                requirements,
                recruiter.getName()
        );

        try {
            return groqService.chat(EMAIL_SYSTEM_PROMPT, userMessage);
        } catch (Exception e) {
            log.warn("Groq email generation failed, using fallback body: {}", e.getMessage());
            return "We came across your profile and believe you could be a great fit for our "
                   + req.getTitle() + " role. We'd love to learn more about your experience "
                   + "and share details about this opportunity.\n\n"
                   + "Click the link below to schedule a quick chat at a time that works for you.";
        }
    }

    private String buildHtmlEmail(String candidateName, String recruiterName,
                                   String body, String schedulingLink, String jobTitle) {
        // Plain, readable HTML — no external dependencies, renders in all email clients
        String paragraphs = body.lines()
                .filter(l -> !l.isBlank())
                .map(l -> "<p style=\"margin:0 0 14px 0;\">" + escapeHtml(l) + "</p>")
                .reduce("", String::concat);

        return """
                <!DOCTYPE html>
                <html>
                <body style="font-family:Arial,sans-serif;font-size:15px;color:#333;max-width:600px;margin:0 auto;padding:24px;">
                  <p style="margin:0 0 20px 0;">Hi %s,</p>
                  %s
                  <div style="margin:28px 0;">
                    <a href="%s"
                       style="display:inline-block;background:#4f46e5;color:#fff;text-decoration:none;
                              padding:12px 28px;border-radius:8px;font-weight:600;font-size:15px;">
                      Schedule Your Interview
                    </a>
                  </div>
                  <p style="margin:0;font-size:13px;color:#999;">
                    This link is unique to you and expires in 7 days. If you have any questions,
                    simply reply to this email.
                  </p>
                  <hr style="border:none;border-top:1px solid #eee;margin:24px 0;"/>
                  <p style="margin:0;font-size:13px;color:#999;">%s · ArshezAI Recruiting</p>
                </body>
                </html>
                """.formatted(candidateName, paragraphs, schedulingLink, recruiterName);
    }

    private void sendEmail(String to, String subject, String htmlBody) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlBody, true);   // true = isHtml
            mailSender.send(message);
        } catch (Exception e) {
            log.error("Failed to send email to {}: {}", to, e.getMessage());
            throw new RuntimeException("Email delivery failed: " + e.getMessage(), e);
        }
    }

    private String extractRequirementsSummary(JobRequisition req) {
        if (req.getRequirementsJson() == null || req.getRequirementsJson().isBlank()) return "";
        try {
            Map<String, Object> r = objectMapper.readValue(req.getRequirementsJson(), new TypeReference<>() {});
            StringBuilder sb = new StringBuilder();
            if (r.get("skills") != null)           sb.append("Skills: ").append(r.get("skills")).append(". ");
            if (r.get("minExperienceYears") != null) sb.append("Min ").append(r.get("minExperienceYears")).append(" yrs exp. ");
            if (r.get("location") != null)          sb.append("Location: ").append(r.get("location")).append(". ");
            if (r.get("workMode") != null)          sb.append("Work mode: ").append(r.get("workMode")).append(".");
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
