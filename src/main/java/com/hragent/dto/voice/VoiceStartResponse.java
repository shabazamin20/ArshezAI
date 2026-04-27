package com.hragent.dto.voice;

/**
 * Response from POST /api/public/voice/start/{token}.
 *
 * The frontend stores conversationId and uses it in every subsequent /turn call.
 * replyText is the opening greeting — spoken aloud immediately by the browser.
 */
public record VoiceStartResponse(
        Long   conversationId,
        String replyText
) {}
