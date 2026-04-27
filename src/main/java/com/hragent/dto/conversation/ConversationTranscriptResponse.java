package com.hragent.dto.conversation;

import com.hragent.model.Conversation;
import com.hragent.model.ConversationTurn;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Full conversation transcript returned when a recruiter clicks a SCHEDULED candidate.
 */
public record ConversationTranscriptResponse(
        Long               conversationId,
        LocalDateTime      startedAt,
        LocalDateTime      endedAt,
        String             outcome,
        List<TurnEntry>    turns
) {
    public record TurnEntry(
            String role,           // USER | ASSISTANT | TOOL
            String content,
            String toolCallsJson,  // non-null only for TOOL role turns
            int    turnIndex,
            LocalDateTime createdAt
    ) {
        public static TurnEntry from(ConversationTurn t) {
            return new TurnEntry(
                    t.getRole().name(),
                    t.getContent(),
                    t.getToolCallsJson(),
                    t.getTurnIndex(),
                    t.getCreatedAt()
            );
        }
    }

    public static ConversationTranscriptResponse from(Conversation conv, List<ConversationTurn> turns) {
        return new ConversationTranscriptResponse(
                conv.getId(),
                conv.getStartedAt(),
                conv.getEndedAt(),
                conv.getOutcome().name(),
                turns.stream().map(TurnEntry::from).toList()
        );
    }
}
