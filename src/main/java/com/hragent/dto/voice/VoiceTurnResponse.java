package com.hragent.dto.voice;

import java.util.List;

/**
 * Response from POST /api/public/voice/turn.
 *
 * replyText         — agent reply, spoken aloud by SpeechSynthesis.
 * conversationEnded — true when agent calls end_call or booking is complete.
 * endReason         — "SCHEDULED" | "DECLINED" | "ABANDONED" | null
 * meetingLink       — Google Meet URL, present only when endReason == SCHEDULED.
 * scheduledAt       — ISO datetime of the booked slot (IST), only when SCHEDULED.
 * slots             — selectable interview slots, populated when get_available_slots was called.
 */
public record VoiceTurnResponse(
        String           replyText,
        boolean          conversationEnded,
        String           endReason,
        String           meetingLink,
        String           scheduledAt,
        List<SlotOption> slots
) {}
