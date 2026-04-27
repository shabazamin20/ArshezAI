package com.hragent.service;

import com.hragent.model.Interview;
import com.hragent.repository.InterviewRepository;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Sends automatic interview reminder emails via @Scheduled job.
 *
 * Runs every 15 minutes. On each run:
 *   • Finds CONFIRMED interviews with slotStart within (now+23h45m, now+24h15m)
 *     that haven't had a 24-hour reminder sent → sends 24h reminder.
 *   • Finds CONFIRMED interviews with slotStart within (now+45m, now+75m)
 *     that haven't had a 1-hour reminder sent → sends 1h reminder.
 *
 * The reminder_24h_sent / reminder_1h_sent flags on the Interview row prevent
 * duplicate sends even if the job fires multiple times in a window.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReminderService {

    private static final DateTimeFormatter DISPLAY_FMT =
            DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy 'at' h:mm a 'IST'");

    private final InterviewRepository interviewRepository;
    private final JavaMailSender      mailSender;

    @Value("${spring.mail.username}")
    private String fromEmail;

    @Value("${app.frontend.base-url}")
    private String baseUrl;

    /**
     * Runs every 15 minutes. The narrow ±15-minute window ensures each reminder
     * is sent approximately at the right time while tolerating job jitter.
     */
    @Scheduled(cron = "0 */15 * * * *")
    @Transactional
    public void sendReminders() {
        LocalDateTime now = LocalDateTime.now();

        // 24-hour reminder window: 23h45m → 24h15m from now
        List<Interview> due24h = interviewRepository.findDueFor24hReminder(
                now.plusMinutes(23 * 60 + 45),
                now.plusMinutes(24 * 60 + 15)
        );

        for (Interview interview : due24h) {
            try {
                sendReminderEmail(interview, "24 hours");
                interview.setReminder24hSent(true);
                interviewRepository.save(interview);
                log.info("24h reminder sent: interviewId={} candidateId={}",
                        interview.getId(), interview.getCandidate().getId());
            } catch (Exception e) {
                log.error("Failed to send 24h reminder for interviewId={}: {}",
                        interview.getId(), e.getMessage(), e);
            }
        }

        // 1-hour reminder window: 45m → 75m from now
        List<Interview> due1h = interviewRepository.findDueFor1hReminder(
                now.plusMinutes(45),
                now.plusMinutes(75)
        );

        for (Interview interview : due1h) {
            try {
                sendReminderEmail(interview, "1 hour");
                interview.setReminder1hSent(true);
                interviewRepository.save(interview);
                log.info("1h reminder sent: interviewId={} candidateId={}",
                        interview.getId(), interview.getCandidate().getId());
            } catch (Exception e) {
                log.error("Failed to send 1h reminder for interviewId={}: {}",
                        interview.getId(), e.getMessage(), e);
            }
        }

        if (!due24h.isEmpty() || !due1h.isEmpty()) {
            log.info("Reminder run complete: 24h={} 1h={}", due24h.size(), due1h.size());
        }
    }

    private void sendReminderEmail(Interview interview, String timeUntil) throws Exception {
        String candidateEmail = interview.getCandidate().getEmail();
        if (candidateEmail == null || candidateEmail.isBlank()) return;

        String candidateName = interview.getCandidate().getName();
        String jobTitle      = interview.getCandidate().getRequisition().getTitle();
        String slotDisplay   = interview.getSlotStart().format(DISPLAY_FMT);
        String meetingLink   = interview.getMeetingLink();

        String meetSection = meetingLink != null
                ? "<p><a href='" + meetingLink + "' style='background:#6d28d9;color:#fff;padding:10px 20px;"
                + "border-radius:6px;text-decoration:none;font-weight:600;display:inline-block;'>Join Google Meet</a></p>"
                : "";

        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:0 auto;padding:24px;">
                  <div style="background:#6d28d9;border-radius:8px 8px 0 0;padding:20px 24px;">
                    <h1 style="color:#fff;margin:0;font-size:18px;">
                      Interview Reminder — %s
                    </h1>
                  </div>
                  <div style="border:1px solid #e5e7eb;border-top:none;border-radius:0 0 8px 8px;padding:24px;">
                    <p style="color:#374151;">Hi %s,</p>
                    <p style="color:#374151;">
                      This is a reminder that your interview for <strong>%s</strong>
                      is coming up in <strong>%s</strong>.
                    </p>
                    <div style="background:#f3f4f6;border-radius:6px;padding:16px;margin:16px 0;">
                      <p style="margin:0 0 4px;color:#6b7280;font-size:13px;">Scheduled for</p>
                      <p style="margin:0;color:#111827;font-weight:600;">%s</p>
                    </div>
                    %s
                    <p style="color:#6b7280;font-size:13px;">Good luck! — ArshezAI Team</p>
                  </div>
                </div>
                """.formatted(timeUntil, candidateName, jobTitle, timeUntil, slotDisplay, meetSection);

        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
        helper.setFrom(fromEmail);
        helper.setTo(candidateEmail);
        helper.setSubject("Reminder: Your " + jobTitle + " interview is in " + timeUntil);
        helper.setText(html, true);
        mailSender.send(msg);
    }
}
