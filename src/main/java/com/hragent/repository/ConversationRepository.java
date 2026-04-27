package com.hragent.repository;

import com.hragent.model.Conversation;
import com.hragent.model.enums.ConversationOutcome;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    List<Conversation> findByCandidateId(Long candidateId);

    Optional<Conversation> findByCandidateIdAndOutcome(Long candidateId, ConversationOutcome outcome);

    List<Conversation> findByOutcome(ConversationOutcome outcome);

    // The most recent conversation for a candidate (for resuming sessions)
    Optional<Conversation> findTopByCandidateIdOrderByStartedAtDesc(Long candidateId);

    long countByOutcome(ConversationOutcome outcome);
}
