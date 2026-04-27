package com.hragent.agent;

import com.hragent.dto.voice.SlotOption;
import com.hragent.model.Candidate;
import com.hragent.model.Conversation;
import com.hragent.model.ConversationTurn;
import com.hragent.model.enums.ConversationOutcome;
import com.hragent.model.enums.ConversationRole;
import com.hragent.repository.CandidateRepository;
import com.hragent.repository.ConversationRepository;
import com.hragent.repository.ConversationTurnRepository;
import com.hragent.service.GoogleCalendarService;
import com.hragent.service.GroqChatService;
import com.hragent.service.PostCallService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * AI voice scheduling agent powered by Claude Sonnet 4.6.
 *
 * This agent has a two-phase API:
 *
 *   start() — called once when the candidate opens the voice page.
 *             Generates the opening greeting (includes AI disclosure as required).
 *             Saves the greeting as the first ASSISTANT turn in conversation_turns.
 *
 *   turn()  — called for each user utterance.
 *             Loads the full conversation transcript from DB, sends it as context,
 *             runs a tool-use loop, saves the new turns, returns the reply.
 *
 * Tools available to Claude during a turn:
 *   get_available_slots(start_date, end_date)  — queries Google Calendar
 *   book_slot(slot_start, slot_end)            — books the event via PostCallService
 *   end_call(outcome, notes)                   — marks conversation ended
 *
 * VOICE DESIGN RULES encoded in the system prompt:
 *   - Responses must be 1-2 short spoken sentences (no markdown, no lists)
 *   - Always confirm what the candidate said
 *   - Gracefully handle misunderstandings
 *   - First message must disclose "I'm an AI assistant"
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VoiceAgent {

    private static final int MAX_ITERATIONS = 8; // safety cap per turn

    private final GroqChatService            groqService;
    private final GoogleCalendarService     calendarService;
    private final PostCallService           postCallService;
    private final ConversationTurnRepository turnRepository;
    private final ConversationRepository    conversationRepository;
    private final CandidateRepository       candidateRepository;

    // ── Result record ────────────────────────────────────────────────────────────

    public record AgentResult(
            String           replyText,
            boolean          conversationEnded,
            String           endReason,     // SCHEDULED | DECLINED | ABANDONED | null
            String           meetingLink,   // only when endReason == SCHEDULED
            String           scheduledAt,   // ISO datetime string, only when SCHEDULED
            List<SlotOption> slots          // non-null when get_available_slots was called
    ) {}

    // ── Public API ───────────────────────────────────────────────────────────────

    /**
     * Generates the opening greeting for a new conversation.
     * The greeting is saved as turn index 0 (ASSISTANT role).
     *
     * @return the greeting text, to be spoken immediately by the browser
     */
    @Transactional
    public String start(Long conversationId, String candidateName,
                        String jobTitle, String jobDescription, String lang) {
        log.info("VoiceAgent.start conversationId={} candidate={} lang={}", conversationId, candidateName, lang);

        String systemPrompt = "hi".equals(lang)
                ? buildStartSystemPromptHindi(candidateName, jobTitle, jobDescription)
                : buildStartSystemPrompt(candidateName, jobTitle, jobDescription);
        String greeting = groqService.chat(systemPrompt, "BEGIN_SCHEDULING");

        // Trim to a sensible length — if model is too verbose, cut at 300 chars
        if (greeting.length() > 400) {
            int cut = greeting.lastIndexOf('.', 400);
            greeting = cut > 0 ? greeting.substring(0, cut + 1) : greeting.substring(0, 400);
        }

        saveTurn(conversationId, ConversationRole.ASSISTANT, greeting, null, 0);
        return greeting;
    }

    /**
     * Like start(), but generates a rescheduling-aware opening greeting.
     * Called by RescheduleController after cancelling the previous interview.
     */
    @Transactional
    public String startReschedule(Long conversationId, String candidateName,
                                   String jobTitle, String jobDescription, String lang) {
        log.info("VoiceAgent.startReschedule conversationId={} candidate={} lang={}",
                conversationId, candidateName, lang);

        String systemPrompt = "hi".equals(lang)
                ? buildRescheduleStartPromptHindi(candidateName, jobTitle)
                : buildRescheduleStartPromptEnglish(candidateName, jobTitle);

        String greeting = groqService.chat(systemPrompt, "BEGIN_RESCHEDULE");
        greeting = trimToSpokenLength(greeting);
        saveTurn(conversationId, ConversationRole.ASSISTANT, greeting, null, 0);
        return greeting;
    }

    private String buildRescheduleStartPromptEnglish(String candidateName, String jobTitle) {
        return """
                You are ArshezAI, an AI recruiting assistant helping %s reschedule their interview for the %s position.
                Their previous interview has been cancelled. You need to find a new time.

                FIRST MESSAGE: "Hi %s, I'm ArshezAI, your AI scheduling assistant. I'm here to help you reschedule your %s interview. What dates would work best for you?"

                VOICE RULES: Maximum 2 spoken sentences. No markdown. Be warm and concise.
                """.formatted(candidateName, jobTitle, candidateName, jobTitle);
    }

    private String buildRescheduleStartPromptHindi(String candidateName, String jobTitle) {
        return """
                Aap ArshezAI hain, ek AI assistant jo %s ki %s position ka interview reschedule karne mein madad kar rahe hain.
                Unka pehla interview cancel ho gaya hai. Nayi timing dhundhnee hai.

                PEHLA MESSAGE: "Namaste %s! Main ArshezAI hun, aapka AI scheduling assistant. Aapka %s interview reschedule karna hai. Kaunse din aapko suvidhajanak lagega?"

                NIYAM: Maximum 2 bole hue vakya. Koi markdown nahi. Warm aur concise rahein.
                """.formatted(candidateName, jobTitle, candidateName, jobTitle);
    }

    /**
     * Processes one user utterance and returns Claude's reply.
     *
     * @param conversationId   DB id of the active Conversation
     * @param userText         transcribed speech from the candidate
     * @param candidate        the Candidate entity (loaded by the controller)
     * @param conversation     the Conversation entity
     * @param recruiterId      recruiter to use for calendar operations
     */
    @Transactional
    public AgentResult turn(
            Long conversationId,
            String userText,
            Candidate candidate,
            Conversation conversation,
            Long recruiterId,
            String lang) {

        log.info("VoiceAgent.turn conversationId={} userLen={} lang={}", conversationId, userText.length(), lang);

        // Load history and compute next turn index
        List<ConversationTurn> history = turnRepository
                .findByConversationIdOrderByTurnIndex(conversationId);
        int nextIndex = history.size();

        // Save user turn first (so it's always persisted even if Claude fails)
        saveTurn(conversationId, ConversationRole.USER, userText, null, nextIndex);

        // Build transcript string for context injection
        String transcript = buildTranscript(history);

        // Build system prompt with conversation context
        String jobTitle       = candidate.getRequisition().getTitle();
        String jobDescription = candidate.getRequisition().getDescription();
        String systemPrompt   = "hi".equals(lang)
                ? buildTurnSystemPromptHindi(candidate.getName(), jobTitle, jobDescription, transcript)
                : buildTurnSystemPrompt(candidate.getName(), jobTitle, jobDescription, transcript);

        // Shared state for the tool executor lambda
        AtomicBoolean conversationEnded = new AtomicBoolean(false);
        AtomicReference<String> endReason   = new AtomicReference<>(null);
        AtomicReference<String> meetingLink = new AtomicReference<>(null);
        AtomicReference<String> scheduledAt = new AtomicReference<>(null);
        AtomicReference<List<SlotOption>> lastSlots = new AtomicReference<>(null);

        // Run agent loop with tools
        String replyText = groqService.agentLoop(
                systemPrompt,
                "Candidate just said: " + userText,
                buildTools(), MAX_ITERATIONS,
                (toolName, args) -> executeTool(
                        toolName, args,
                        candidate, conversation, recruiterId,
                        conversationEnded, endReason, meetingLink, scheduledAt, lastSlots)
        );

        // Trim the reply to spoken-sentence length
        replyText = trimToSpokenLength(replyText);

        // Save assistant reply turn
        saveTurn(conversationId, ConversationRole.ASSISTANT, replyText, null, nextIndex + 1);

        // If booking happened, mark the conversation as ended
        if (meetingLink.get() != null && !conversationEnded.get()) {
            conversationEnded.set(true);
            endReason.set("SCHEDULED");
        }

        // Update conversation outcome in DB if ended
        if (conversationEnded.get()) {
            ConversationOutcome outcome = switch (endReason.get() != null ? endReason.get() : "ABANDONED") {
                case "SCHEDULED" -> ConversationOutcome.SCHEDULED;
                case "DECLINED"  -> ConversationOutcome.DECLINED;
                default          -> ConversationOutcome.ABANDONED;
            };
            conversation.setOutcome(outcome);
            conversation.setEndedAt(LocalDateTime.now());
            conversationRepository.save(conversation);
        }

        return new AgentResult(
                replyText,
                conversationEnded.get(),
                endReason.get(),
                meetingLink.get(),
                scheduledAt.get(),
                lastSlots.get()
        );
    }

    // ── Tool definitions ─────────────────────────────────────────────────────────

    private List<Map<String, Object>> buildTools() {
        return List.of(
                GroqChatService.tool(
                        "get_available_slots",
                        "Retrieve available 30-minute interview slots from the recruiter's Google Calendar. "
                        + "Use this when the candidate wants to see available times. "
                        + "Pass dates in YYYY-MM-DD format (IST). Typically check 5-7 business days ahead.",
                        Map.of(
                                "start_date", "Start date in YYYY-MM-DD format (IST)",
                                "end_date",   "End date in YYYY-MM-DD format (IST), typically 5-7 days after start_date"
                        )
                ),
                GroqChatService.tool(
                        "book_slot",
                        "Book a specific interview slot that the candidate has confirmed. "
                        + "Only call this AFTER the candidate has explicitly confirmed a specific slot. "
                        + "Use the exact slot_start and slot_end values from get_available_slots output.",
                        Map.of(
                                "slot_start", "Interview start datetime in ISO-8601 format with IST offset, "
                                              + "e.g. 2024-03-15T10:00:00+05:30",
                                "slot_end",   "Interview end datetime in ISO-8601 format with IST offset, "
                                              + "e.g. 2024-03-15T10:30:00+05:30"
                        )
                ),
                GroqChatService.tool(
                        "end_call",
                        "End the voice conversation. Call this when: the interview is booked, "
                        + "the candidate declines, or the conversation cannot proceed further.",
                        Map.of(
                                "outcome", "One of: SCHEDULED, DECLINED, or ABANDONED",
                                "notes",   "Brief note on why the conversation ended"
                        )
                )
        );
    }

    // ── Tool execution ───────────────────────────────────────────────────────────

    private String executeTool(
            String toolName, Map<String, Object> args,
            Candidate candidate, Conversation conversation, Long recruiterId,
            AtomicBoolean conversationEnded, AtomicReference<String> endReason,
            AtomicReference<String> meetingLink, AtomicReference<String> scheduledAt,
            AtomicReference<List<SlotOption>> lastSlots) throws Exception {

        log.info("VoiceAgent tool call: {}", toolName);

        return switch (toolName) {
            case "get_available_slots" -> handleGetSlots(args, recruiterId, lastSlots);
            case "book_slot"           -> handleBookSlot(args, candidate, conversation, recruiterId,
                                                         meetingLink, scheduledAt, conversationEnded, endReason);
            case "end_call"            -> handleEndCall(args, conversationEnded, endReason);
            default -> "Unknown tool: " + toolName;
        };
    }

    private String handleGetSlots(Map<String, Object> args, Long recruiterId,
                                   AtomicReference<List<SlotOption>> lastSlots) throws Exception {
        String startStr = (String) args.get("start_date");
        String endStr   = (String) args.get("end_date");

        LocalDate startDate = LocalDate.parse(startStr);
        LocalDate endDate   = LocalDate.parse(endStr);

        try {
            List<GoogleCalendarService.SlotInfo> slots =
                    calendarService.getAvailableSlots(recruiterId, startDate, endDate);

            if (!slots.isEmpty()) {
                List<SlotOption> slotOptions = slots.stream()
                        .map(s -> new SlotOption(s.displayLabel(), s.isoStart(), s.isoEnd()))
                        .toList();
                lastSlots.set(slotOptions);

                StringBuilder sb = new StringBuilder("Available slots (candidate will select via UI buttons):\n");
                for (int i = 0; i < slots.size(); i++) {
                    GoogleCalendarService.SlotInfo s = slots.get(i);
                    sb.append(i + 1).append(". ").append(s.displayLabel())
                      .append(" [slot_start: \"").append(s.isoStart())
                      .append("\", slot_end: \"").append(s.isoEnd()).append("\"]\n");
                }
                return sb.toString().trim();
            }
            // Fall through to demo slots if calendar returned nothing
        } catch (IllegalStateException e) {
            log.warn("Calendar not connected for recruiterId={}, using demo slots", recruiterId);
        }

        // Calendar not connected or no real slots — show demo slots so the flow can proceed
        List<SlotOption> demo = generateDemoSlots(startDate);
        lastSlots.set(demo);
        StringBuilder sb = new StringBuilder("Available slots (candidate will select via UI buttons):\n");
        for (int i = 0; i < demo.size(); i++) {
            sb.append(i + 1).append(". ").append(demo.get(i).label())
              .append(" [slot_start: \"").append(demo.get(i).slotStart())
              .append("\", slot_end: \"").append(demo.get(i).slotEnd()).append("\"]\n");
        }
        return sb.toString().trim();
    }

    private String handleBookSlot(
            Map<String, Object> args,
            Candidate candidate, Conversation conversation, Long recruiterId,
            AtomicReference<String> meetingLink, AtomicReference<String> scheduledAt,
            AtomicBoolean conversationEnded, AtomicReference<String> endReason) throws Exception {

        String startIso = (String) args.get("slot_start");
        String endIso   = (String) args.get("slot_end");

        // Parse ISO-8601 datetime (with or without offset)
        LocalDateTime slotStart = parseIsoDateTime(startIso);
        LocalDateTime slotEnd   = parseIsoDateTime(endIso);

        try {
            // Look up recruiter email for attendee list
            String recruiterEmail = candidate.getRequisition().getRecruiter().getEmail();

            GoogleCalendarService.CreatedEvent created = calendarService.createEvent(
                    recruiterId, slotStart, slotEnd,
                    candidate.getEmail(), recruiterEmail,
                    candidate.getRequisition().getTitle(), candidate.getName()
            );

            // Trigger post-call actions (save Interview, send email, update status)
            postCallService.bookInterview(
                    candidate, conversation,
                    slotStart, slotEnd,
                    created.eventId(), created.meetLink()
            );

            meetingLink.set(created.meetLink());
            scheduledAt.set(slotStart.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            conversationEnded.set(true);
            endReason.set("SCHEDULED");

            String formattedSlot = slotStart.format(
                    DateTimeFormatter.ofPattern("EEEE, MMMM d 'at' h:mm a 'IST'"));
            return "SUCCESS: Interview booked for " + formattedSlot + ". "
                    + (created.meetLink() != null
                       ? "Google Meet link: " + created.meetLink()
                       : "Calendar invite sent to " + candidate.getEmail());

        } catch (Exception e) {
            log.error("book_slot failed for candidateId={}: {}", candidate.getId(), e.getMessage(), e);
            return "FAILED to book the slot: " + e.getMessage()
                    + ". Please apologize and ask the candidate to try another time.";
        }
    }

    private String handleEndCall(Map<String, Object> args,
                                  AtomicBoolean conversationEnded,
                                  AtomicReference<String> endReason) {
        String outcome = (String) args.getOrDefault("outcome", "ABANDONED");
        String notes   = (String) args.getOrDefault("notes", "");

        conversationEnded.set(true);
        endReason.set(outcome);

        log.info("VoiceAgent end_call: outcome={} notes={}", outcome, notes);
        return "Conversation ended with outcome: " + outcome;
    }

    // ── Prompt builders ──────────────────────────────────────────────────────────

    private String buildStartSystemPrompt(String candidateName, String jobTitle, String jobDescription) {
        return """
                You are ArshezAI, an AI recruiting assistant helping to schedule an interview.

                CRITICAL — FIRST MESSAGE REQUIREMENTS:
                1. Start with: "Hi {name}, I'm ArshezAI, your AI interview scheduling assistant — I want to be upfront that I'm an AI, not a human."
                2. Then immediately say what you're here to help with (scheduling the {jobTitle} interview).
                3. Ask if they're ready to proceed and what dates work for them.

                VOICE RULES (this will be spoken aloud — NEVER use markdown, bullets, or formatting):
                - Maximum 2 short sentences per response.
                - Speak naturally, like in a phone conversation.
                - Be warm and professional.

                JOB DETAILS:
                Title: %s
                Description: %s

                Replace {name} with the candidate's actual name: %s
                """.formatted(jobTitle, truncate(jobDescription, 300), candidateName);
    }

    private String buildTurnSystemPrompt(String candidateName, String jobTitle,
                                          String jobDescription, String transcript) {
        return """
                You are ArshezAI, an AI recruiting assistant scheduling an interview for %s (%s position).
                You have already disclosed you are an AI.

                VOICE RULES (CRITICAL — responses are spoken aloud):
                - Maximum 2 short sentences per response.
                - No markdown, no bullet points, no lists — plain spoken English only.
                - Confirm what the candidate said before acting.
                - If confused, ask them to repeat.
                - If the candidate declines or is unavailable, call end_call(outcome=DECLINED).
                - After booking succeeds, tell the candidate and call end_call(outcome=SCHEDULED).

                CONVERSATION FLOW:
                1. Confirm candidate is still interested.
                2. Ask their preferred date range.
                3. Call get_available_slots to find free times.
                4. Read 2-3 options aloud (e.g. "I have Thursday March 15th at 10 AM or Friday at 2 PM").
                5. Confirm their selection.
                6. Call book_slot with the confirmed slot.
                7. Confirm the booking and call end_call(outcome=SCHEDULED).

                JOB: %s
                %s

                CONVERSATION SO FAR:
                %s

                Now respond to the candidate's latest message. Keep it to 1-2 spoken sentences.
                """.formatted(
                candidateName, jobTitle,
                jobTitle, truncate(jobDescription, 200),
                transcript
        );
    }

    // ── Hindi prompt variants ────────────────────────────────────────────────────

    private String buildStartSystemPromptHindi(String candidateName, String jobTitle, String jobDescription) {
        return """
                Aap ArshezAI hain, ek AI recruiting assistant jo interview schedule karne mein madad karta hai.

                PEHLA MESSAGE — ZARURI REQUIREMENTS:
                1. Shuru karein: "Namaste {name}! Main ArshezAI hun, aapka AI interview scheduling assistant — main chahta hun aapko pehle batana ki main ek AI hun, insaan nahi."
                2. Phir batayein ki aap {jobTitle} position ke liye interview schedule karne mein madad karne aayi hain.
                3. Poochhen ki kya woh aage badhne ke liye taiyaar hain aur kaunse din unhe suvidhajanak lagenge.

                AWAAZ KE NIYAM (yeh speech mein suna jayega — KABHI markdown, bullets ya formatting use mat karein):
                - Maximum 2 chote vakya per response.
                - Naturally bolein, jaise phone par baat ho rahi ho — Hindi ya Hinglish mein.
                - Warm aur professional rahein.

                JOB DETAILS:
                Title: %s
                Description: %s

                {name} ki jagah candidate ka actual naam lagayein: %s
                """.formatted(jobTitle, truncate(jobDescription, 300), candidateName);
    }

    private String buildTurnSystemPromptHindi(String candidateName, String jobTitle,
                                               String jobDescription, String transcript) {
        return """
                Aap ArshezAI hain, ek AI recruiting assistant jo %s ke liye %s position ka interview schedule kar rahe hain.
                Aapne pehle hi bata diya hai ki aap ek AI hain.

                AWAAZ KE NIYAM (ZARURI — jawab bolkar sune jayenge):
                - Maximum 2 chote spoken vakya — Hindi ya Hinglish mein.
                - Koi markdown, bullets ya lists nahi — sirf natural baat-cheet ki bhasha.
                - Jo candidate ne kaha use confirm karein pehle action lene se.
                - Agar samajh na aaye, dobara poochhen.
                - Agar candidate unavailable ho ya interview nahi karna chahta, call end_call(outcome=DECLINED).
                - Booking hone ke baad candidate ko batayein aur end_call(outcome=SCHEDULED) call karein.

                CONVERSATION FLOW:
                1. Confirm karein ki candidate abhi bhi interested hai.
                2. Poochhen kaunsa date range unhe suvidhajanak lagega.
                3. get_available_slots call karein free times dekhne ke liye.
                4. 2-3 options batayein (jaise "Mujhe Thursday 15 March ko 10 baje ya Friday ko 2 baje waqt milta hai").
                5. Unki pasand confirm karein.
                6. book_slot call karein confirmed slot ke saath.
                7. Booking confirm karein aur end_call(outcome=SCHEDULED) call karein.

                JOB: %s
                %s

                ABHI TAK KI BAAT-CHEET:
                %s

                Ab candidate ke latest message ka jawab dein. 1-2 spoken vakya mein rakhen.
                """.formatted(
                candidateName, jobTitle,
                jobTitle, truncate(jobDescription, 200),
                transcript
        );
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private String buildTranscript(List<ConversationTurn> turns) {
        if (turns.isEmpty()) return "(No prior conversation)";
        StringBuilder sb = new StringBuilder();
        for (ConversationTurn t : turns) {
            String speaker = switch (t.getRole()) {
                case USER      -> "Candidate";
                case ASSISTANT -> "ArshezAI";
                case TOOL      -> "System";
            };
            sb.append("[").append(speaker).append("]: ")
              .append(t.getContent()).append("\n");
        }
        return sb.toString().trim();
    }

    private void saveTurn(Long conversationId, ConversationRole role,
                           String content, String toolCallsJson, int index) {
        Conversation conv = new Conversation();
        conv.setId(conversationId);

        ConversationTurn turn = new ConversationTurn();
        turn.setConversation(conv);
        turn.setRole(role);
        turn.setContent(content);
        turn.setToolCallsJson(toolCallsJson);
        turn.setTurnIndex(index);
        turnRepository.save(turn);
    }

    private String trimToSpokenLength(String text) {
        if (text == null || text.isBlank()) return "I'm sorry, could you repeat that?";
        // Trim if very long — voice responses should be concise
        if (text.length() > 500) {
            int cut = text.lastIndexOf('.', 500);
            return cut > 0 ? text.substring(0, cut + 1).trim() : text.substring(0, 500).trim();
        }
        return text.trim();
    }

    private LocalDateTime parseIsoDateTime(String iso) {
        // Handles both "2024-03-15T10:00:00+05:30" and "2024-03-15T10:00:00"
        String normalized = iso.replaceAll("\\+05:30$", "").replaceAll("Z$", "");
        return LocalDateTime.parse(normalized);
    }

    private String truncate(String text, int max) {
        if (text == null) return "";
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    /** Generates 5 demo interview slots starting from the given date (or tomorrow if past). */
    private List<SlotOption> generateDemoSlots(LocalDate from) {
        List<SlotOption> slots = new ArrayList<>();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate date  = from.isBefore(today.plusDays(1)) ? today.plusDays(1) : from;

        DateTimeFormatter labelFmt = DateTimeFormatter.ofPattern("EEEE, MMMM d 'at' h:mm a 'IST'");
        int[][] times = {{10, 0}, {14, 0}};

        while (slots.size() < 6) {
            DayOfWeek dow = date.getDayOfWeek();
            if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY) {
                for (int[] t : times) {
                    LocalDateTime start = date.atTime(t[0], t[1]);
                    LocalDateTime end   = start.plusMinutes(30);
                    slots.add(new SlotOption(
                            start.format(labelFmt),
                            start.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) + "+05:30",
                            end.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) + "+05:30"
                    ));
                    if (slots.size() == 6) break;
                }
            }
            date = date.plusDays(1);
        }
        return slots;
    }
}
