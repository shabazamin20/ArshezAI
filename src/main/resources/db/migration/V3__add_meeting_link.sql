-- Phase 6: Add meeting_link to interviews table
-- Stores the Google Meet URL returned when the calendar event is created.
ALTER TABLE interviews
    ADD COLUMN meeting_link VARCHAR(500) AFTER google_calendar_event_id;
