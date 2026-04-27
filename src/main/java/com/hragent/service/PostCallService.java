package com.hragent.service;

import com.hragent.model.*;
import com.hragent.model.enums.CandidateStatus;
import com.hragent.model.enums.ConversationOutcome;
import com.hragent.model.enums.InterviewStatus;
import com.hragent.repository.*;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Handles everything that happens after the voice agent successfully books an interview:
 *
 *   1. Creates an Interview row in the database
 *   2. Sends a confirmation email to the candidate with meeting details
 *   3. Updates the candidate status to SCHEDULED
 *   4. Marks the conversation as SCHEDULED
 *
 * Called by VoiceAgent's book_slot tool executor.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PostCallService {

    private static final DateTimeFormatter DISPLAY_FMT =
            DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy 'at' h:mm a 'IST'");

    private final InterviewRepository    interviewRepository;
    private final CandidateRepository    candidateRepository;
    private final ConversationRepository conversationRepository;
    private final JavaMailSender         mailSender;

    @Value("${spring.mail.username}")
    private String fromEmail;

    /**
     * Books the interview: persists entities, sends email, updates statuses.
     *
     * @param candidate      the candidate being booked
     * @param conversation   the voice conversation that led to this booking
     * @param slotStart      interview start (IST)
     * @param slotEnd        interview end (IST)
     * @param calendarEventId Google Calendar event ID
     * @param meetingLink    Google Meet URL (may be null if Calendar API didn't return one)
     * @return the meetingLink so the voice agent can include it in its reply
     */
    @Transactional
    public String bookInterview(
            Candidate candidate,
            Conversation conversation,
            LocalDateTime slotStart,
            LocalDateTime slotEnd,
            String calendarEventId,
            String meetingLink) {

        // 1. Persist interview row
        Interview interview = new Interview();
        interview.setCandidate(candidate);
        interview.setSlotStart(slotStart);
        interview.setSlotEnd(slotEnd);
        interview.setGoogleCalendarEventId(calendarEventId);
        interview.setMeetingLink(meetingLink);
        interview.setStatus(InterviewStatus.CONFIRMED);
        interviewRepository.save(interview);
        log.info("Interview created: id={} candidateId={} slot={}",
                interview.getId(), candidate.getId(), slotStart);

        // 2. Update candidate status
        candidate.setStatus(CandidateStatus.SCHEDULED);
        candidateRepository.save(candidate);

        // 3. Mark conversation as SCHEDULED
        conversation.setOutcome(ConversationOutcome.SCHEDULED);
        conversation.setEndedAt(LocalDateTime.now());
        conversationRepository.save(conversation);

        // 4. Send confirmation email (best-effort — don't fail the booking if email fails)
        if (candidate.getEmail() != null && !candidate.getEmail().isBlank()) {
            try {
                sendConfirmationEmail(candidate, slotStart, slotEnd, meetingLink);
            } catch (Exception e) {
                log.error("Failed to send confirmation email to candidateId={}: {}",
                        candidate.getId(), e.getMessage(), e);
                // Don't throw — the booking is saved, email is non-critical
            }
        }

        return meetingLink;
    }

    private void sendConfirmationEmail(Candidate candidate,
                                       LocalDateTime slotStart, LocalDateTime slotEnd,
                                       String meetingLink) throws Exception {
        String jobTitle = candidate.getRequisition().getTitle();
        String formattedSlot = slotStart.format(DISPLAY_FMT);
        String endTime = slotEnd.format(DateTimeFormatter.ofPattern("h:mm a 'IST'"));

        String meetSection = meetingLink != null
                ? "<p>Join via Google Meet:<br>"
                + "<a href='" + meetingLink + "' style='color:#6d28d9;font-weight:bold;'>"
                + meetingLink + "</a></p>"
                : "<p>A Google Calendar invite has been sent to your email with meeting details.</p>";

        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:0 auto;padding:24px;">
                  <div style="background:#6d28d9;border-radius:8px 8px 0 0;padding:20px 24px;">
                    <h1 style="color:#fff;margin:0;font-size:20px;">Interview Confirmed!</h1>
                  </div>
                  <div style="border:1px solid #e5e7eb;border-top:none;border-radius:0 0 8px 8px;padding:24px;">
                    <p style="color:#374151;">Hi %s,</p>
                    <p style="color:#374151;">
                      Your interview for the <strong>%s</strong> position has been confirmed.
                    </p>
                    <div style="background:#f3f4f6;border-radius:6px;padding:16px;margin:16px 0;">
                      <p style="margin:0 0 8px;color:#6b7280;font-size:13px;text-transform:uppercase;">Interview Details</p>
                      <p style="margin:0;color:#111827;font-weight:600;">%s – %s</p>
                    </div>
                    %s
                    <p style="color:#6b7280;font-size:13px;">
                      A calendar invite has been sent to this email address.<br>
                      If you need to reschedule, please reply to this email.
                    </p>
                    <p style="color:#374151;">Good luck!<br><strong>ArshezAI Team</strong></p>
                  </div>
                </div>
                """.formatted(
                candidate.getName(), jobTitle, formattedSlot, endTime, meetSection);

        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
        helper.setFrom(fromEmail);
        helper.setTo(candidate.getEmail());
        helper.setSubject("Interview Confirmed: " + jobTitle);
        helper.setText(html, true);
        mailSender.send(msg);

        log.info("Confirmation email sent to candidateId={}", candidate.getId());
    }
}
