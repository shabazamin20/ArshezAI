-- Phase 7: Track which reminder emails have already been sent for each interview.
-- Prevents the @Scheduled job from sending duplicate reminders.
ALTER TABLE interviews
    ADD COLUMN reminder_24h_sent TINYINT(1) NOT NULL DEFAULT 0 AFTER meeting_link,
    ADD COLUMN reminder_1h_sent  TINYINT(1) NOT NULL DEFAULT 0 AFTER reminder_24h_sent;
