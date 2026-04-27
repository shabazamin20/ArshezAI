package com.hragent.service;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.json.JsonFactory;
import com.google.api.services.calendar.Calendar;
import com.google.api.services.calendar.CalendarScopes;
import com.google.api.services.calendar.model.*;
import com.hragent.config.GoogleCalendarConfig;
import com.hragent.model.Recruiter;
import com.hragent.repository.RecruiterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Handles all Google Calendar operations for ArshezAI.
 *
 * OAuth2 flow (one-time per recruiter):
 *   1. Recruiter clicks "Connect Google Calendar" → GET /api/auth/google
 *   2. GoogleAuthController redirects to Google consent screen
 *   3. Google redirects back to /api/auth/google/callback?code=...
 *   4. GoogleAuthController exchanges code → stores refresh_token on Recruiter row
 *
 * After that, this service builds a Calendar client from the stored refresh_token
 * on every request (auto-refreshed by the Google SDK).
 *
 * All times are in IST (Asia/Kolkata = UTC+5:30).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleCalendarService {

    private static final String APP_NAME     = "ArshezAI";
    private static final ZoneId IST          = ZoneId.of("Asia/Kolkata");
    private static final int    SLOT_MINUTES = 30;
    private static final int    DAY_START    = 10; // 10:00 AM IST
    private static final int    DAY_END      = 18; // 6:00 PM IST (last slot starts at 17:30)
    private static final int    MAX_SLOTS    = 10;

    private final GoogleCalendarConfig calConfig;
    private final HttpTransport        httpTransport;
    private final JsonFactory          jsonFactory;
    private final RecruiterRepository  recruiterRepository;

    // ── OAuth2 helpers ──────────────────────────────────────────────────────────

    /**
     * Builds the Google OAuth2 authorization URL for a recruiter.
     * The recruiter's ID is encoded in the 'state' parameter for CSRF protection.
     */
    public String buildAuthorizationUrl(Long recruiterId) {
        try {
            GoogleAuthorizationCodeFlow flow = buildFlow();
            return flow.newAuthorizationUrl()
                    .setRedirectUri(calConfig.getRedirectUri())
                    .setState(String.valueOf(recruiterId))
                    .set("prompt", "consent")   // force consent screen to get refresh_token every time
                    .build();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to build Google auth URL", e);
        }
    }

    /**
     * Exchanges the authorization code for tokens and saves the refresh_token
     * on the Recruiter entity. Called from GoogleAuthController callback.
     *
     * @return the refresh_token (for logging purposes only — never log it)
     */
    public void exchangeCodeAndSaveToken(String code, Long recruiterId) {
        try {
            GoogleAuthorizationCodeFlow flow = buildFlow();
            GoogleTokenResponse tokenResponse = flow.newTokenRequest(code)
                    .setRedirectUri(calConfig.getRedirectUri())
                    .execute();

            String refreshToken = tokenResponse.getRefreshToken();
            if (refreshToken == null || refreshToken.isBlank()) {
                throw new IllegalStateException(
                    "No refresh_token received — make sure 'access_type=offline' and 'prompt=consent' are set");
            }

            Recruiter recruiter = recruiterRepository.findById(recruiterId)
                    .orElseThrow(() -> new IllegalArgumentException("Recruiter not found: " + recruiterId));
            recruiter.setGoogleRefreshToken(refreshToken);
            recruiterRepository.save(recruiter);

            log.info("Google Calendar connected for recruiterId={}", recruiterId);
        } catch (IOException e) {
            log.error("Failed to exchange Google auth code for recruiterId={}: {}", recruiterId, e.getMessage(), e);
            throw new IllegalStateException("Google token exchange failed", e);
        }
    }

    // ── Calendar operations ─────────────────────────────────────────────────────

    /**
     * Returns available 30-minute interview slots between startDate and endDate,
     * working hours 10:00–18:00 IST, excluding existing calendar events.
     *
     * @return list of formatted slot strings for the voice agent to read aloud
     */
    public List<SlotInfo> getAvailableSlots(Long recruiterId, LocalDate startDate, LocalDate endDate) {
        try {
            Calendar calService = buildCalendarService(recruiterId);

            // Fetch all events in the date range
            ZonedDateTime rangeStart = startDate.atStartOfDay(IST);
            ZonedDateTime rangeEnd   = endDate.plusDays(1).atStartOfDay(IST);

            Events events = calService.events().list("primary")
                    .setTimeMin(new com.google.api.client.util.DateTime(
                            rangeStart.toInstant().toEpochMilli()))
                    .setTimeMax(new com.google.api.client.util.DateTime(
                            rangeEnd.toInstant().toEpochMilli()))
                    .setSingleEvents(true)
                    .setOrderBy("startTime")
                    .execute();

            List<Event> items = events.getItems() != null ? events.getItems() : List.of();

            // Collect busy intervals (start, end) in IST
            List<ZonedDateTime[]> busySlots = new ArrayList<>();
            for (Event event : items) {
                EventDateTime start = event.getStart();
                EventDateTime end   = event.getEnd();
                if (start == null || end == null) continue;

                ZonedDateTime s = parseEventDateTime(start);
                ZonedDateTime e = parseEventDateTime(end);
                if (s != null && e != null) {
                    busySlots.add(new ZonedDateTime[]{s, e});
                }
            }

            // Generate free 30-minute slots
            List<SlotInfo> freeSlots = new ArrayList<>();
            ZonedDateTime now = ZonedDateTime.now(IST).plusMinutes(30); // minimum buffer

            for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
                // Skip weekends
                DayOfWeek dow = date.getDayOfWeek();
                if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) continue;

                for (int hour = DAY_START; hour < DAY_END; hour++) {
                    for (int min = 0; min < 60; min += SLOT_MINUTES) {
                        ZonedDateTime slotStart = date.atTime(hour, min).atZone(IST);
                        ZonedDateTime slotEnd   = slotStart.plusMinutes(SLOT_MINUTES);

                        // Skip past slots
                        if (slotStart.isBefore(now)) continue;

                        // Skip if overlaps any busy period
                        boolean busy = busySlots.stream().anyMatch(busy2 ->
                                slotStart.isBefore(busy2[1]) && slotEnd.isAfter(busy2[0])
                        );

                        if (!busy) {
                            freeSlots.add(new SlotInfo(slotStart.toLocalDateTime(), slotEnd.toLocalDateTime()));
                            if (freeSlots.size() >= MAX_SLOTS) break;
                        }
                    }
                    if (freeSlots.size() >= MAX_SLOTS) break;
                }
                if (freeSlots.size() >= MAX_SLOTS) break;
            }

            return freeSlots;

        } catch (IOException e) {
            log.error("Failed to get available slots for recruiterId={}: {}", recruiterId, e.getMessage(), e);
            throw new IllegalStateException("Could not fetch calendar availability", e);
        }
    }

    /**
     * Creates a Google Calendar event with a Google Meet link.
     *
     * @return the created event's ID and Meet link
     */
    public CreatedEvent createEvent(Long recruiterId, LocalDateTime slotStart, LocalDateTime slotEnd,
                                    String candidateEmail, String recruiterEmail,
                                    String jobTitle, String candidateName) {
        try {
            Calendar calService = buildCalendarService(recruiterId);

            com.google.api.client.util.DateTime startDt = new com.google.api.client.util.DateTime(
                    slotStart.atZone(IST).toInstant().toEpochMilli());
            com.google.api.client.util.DateTime endDt = new com.google.api.client.util.DateTime(
                    slotEnd.atZone(IST).toInstant().toEpochMilli());

            List<EventAttendee> attendees = new ArrayList<>();
            attendees.add(new EventAttendee().setEmail(candidateEmail));
            if (recruiterEmail != null && !recruiterEmail.isBlank()) {
                attendees.add(new EventAttendee().setEmail(recruiterEmail).setOrganizer(true));
            }

            Event event = new Event()
                    .setSummary("Interview: " + candidateName + " — " + jobTitle)
                    .setDescription(
                        "Interview scheduled via ArshezAI for the " + jobTitle + " position.\n"
                        + "Candidate: " + candidateName)
                    .setStart(new EventDateTime().setDateTime(startDt).setTimeZone("Asia/Kolkata"))
                    .setEnd(new EventDateTime().setDateTime(endDt).setTimeZone("Asia/Kolkata"))
                    .setAttendees(attendees)
                    .setConferenceData(new ConferenceData()
                            .setCreateRequest(new CreateConferenceRequest()
                                    .setRequestId(UUID.randomUUID().toString())
                                    .setConferenceSolutionKey(
                                            new ConferenceSolutionKey().setType("hangoutsMeet"))));

            Event created = calService.events().insert("primary", event)
                    .setConferenceDataVersion(1)
                    .setSendUpdates("all")   // sends email invites to all attendees
                    .execute();

            String meetLink = created.getHangoutLink();
            if (meetLink == null && created.getConferenceData() != null) {
                List<EntryPoint> entryPoints = created.getConferenceData().getEntryPoints();
                if (entryPoints != null && !entryPoints.isEmpty()) {
                    meetLink = entryPoints.get(0).getUri();
                }
            }

            log.info("Calendar event created: id={} meetLink={}", created.getId(), meetLink != null ? "present" : "null");
            return new CreatedEvent(created.getId(), meetLink);

        } catch (IOException e) {
            log.error("Failed to create calendar event for recruiterId={}: {}", recruiterId, e.getMessage(), e);
            throw new IllegalStateException("Could not create calendar event", e);
        }
    }

    // ── Private helpers ─────────────────────────────────────────────────────────

    private GoogleAuthorizationCodeFlow buildFlow() throws IOException {
        GoogleClientSecrets secrets = new GoogleClientSecrets()
                .setInstalled(new GoogleClientSecrets.Details()
                        .setClientId(calConfig.getClientId())
                        .setClientSecret(calConfig.getClientSecret()));

        return new GoogleAuthorizationCodeFlow.Builder(
                httpTransport, jsonFactory, secrets,
                List.of(CalendarScopes.CALENDAR_EVENTS, "https://www.googleapis.com/auth/calendar.readonly"))
                .setAccessType("offline")
                .build();
    }

    private Calendar buildCalendarService(Long recruiterId) {
        Recruiter recruiter = recruiterRepository.findById(recruiterId)
                .orElseThrow(() -> new IllegalArgumentException("Recruiter not found: " + recruiterId));

        String refreshToken = recruiter.getGoogleRefreshToken();
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new IllegalStateException(
                "Recruiter " + recruiterId + " has not connected Google Calendar. " +
                "Ask them to visit /api/auth/google first.");
        }

        try {
            GoogleClientSecrets secrets = new GoogleClientSecrets()
                    .setInstalled(new GoogleClientSecrets.Details()
                            .setClientId(calConfig.getClientId())
                            .setClientSecret(calConfig.getClientSecret()));

            GoogleAuthorizationCodeFlow flow = new GoogleAuthorizationCodeFlow.Builder(
                    httpTransport, jsonFactory, secrets,
                    List.of(CalendarScopes.CALENDAR_EVENTS))
                    .setAccessType("offline")
                    .build();

            // Build credential from the stored refresh token.
            // The SDK will automatically refresh the access token when it expires.
            Credential credential = flow.loadCredential(recruiterId.toString());
            if (credential == null) {
                // No stored credential — create one from the refresh token
                credential = flow.createAndStoreCredential(
                        new GoogleTokenResponse().setRefreshToken(refreshToken),
                        recruiterId.toString());
            }

            return new Calendar.Builder(httpTransport, jsonFactory, credential)
                    .setApplicationName(APP_NAME)
                    .build();

        } catch (IOException e) {
            throw new IllegalStateException("Failed to build Google Calendar client", e);
        }
    }

    private ZonedDateTime parseEventDateTime(EventDateTime edt) {
        if (edt.getDateTime() != null) {
            return Instant.ofEpochMilli(edt.getDateTime().getValue())
                    .atZone(IST);
        }
        if (edt.getDate() != null) {
            // All-day event — treat as busy all day
            return LocalDate.parse(edt.getDate().toStringRfc3339())
                    .atStartOfDay(IST);
        }
        return null;
    }

    // ── Value objects ──────────────────────────────────────────────────────────

    /**
     * A single available interview slot.
     */
    public record SlotInfo(LocalDateTime start, LocalDateTime end) {
        private static final DateTimeFormatter DISPLAY_FMT =
                DateTimeFormatter.ofPattern("EEEE, MMMM d 'at' h:mm a");
        private static final DateTimeFormatter ISO_FMT =
                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'+05:30'");

        /** Human-readable label for the voice agent to read aloud. */
        public String displayLabel() {
            return start.format(DISPLAY_FMT) + " IST";
        }

        /** ISO datetime string the agent passes to book_slot. */
        public String isoStart() {
            return start.format(ISO_FMT);
        }

        public String isoEnd() {
            return end.format(ISO_FMT);
        }
    }

    /**
     * Result of a successful event creation.
     */
    public record CreatedEvent(String eventId, String meetLink) {}
}
