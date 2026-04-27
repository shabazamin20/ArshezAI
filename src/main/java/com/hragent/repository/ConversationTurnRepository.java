package com.hragent.repository;

import com.hragent.model.ConversationTurn;
import com.hragent.model.enums.ConversationRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationTurnRepository extends JpaRepository<ConversationTurn, Long> {

    // Full history for a conversation, in order
    List<ConversationTurn> findByConversationIdOrderByTurnIndex(Long conversationId);

    // Last N turns — for building a bounded context window
    List<ConversationTurn> findTop20ByConversationIdOrderByTurnIndexDesc(Long conversationId);

    Optional<ConversationTurn> findByConversationIdAndTurnIndex(Long conversationId, int turnIndex);

    List<ConversationTurn> findByConversationIdAndRole(Long conversationId, ConversationRole role);

    int countByConversationId(Long conversationId);
}
