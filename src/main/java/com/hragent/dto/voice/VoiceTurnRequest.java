package com.hragent.dto.voice;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for POST /api/public/voice/turn.
 *
 * lang: "en" (default) or "hi" — controls which language Claude responds in.
 *       "hi" instructs Claude to use Hindi/Hinglish, useful for Indian candidates
 *       more comfortable speaking in Hindi.
 */
public record VoiceTurnRequest(
        @NotNull  Long   conversationId,
        @NotBlank String userText,
        String lang   // "en" | "hi" — nullable, defaults to "en"
) {}
