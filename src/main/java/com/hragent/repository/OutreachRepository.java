package com.hragent.repository;

import com.hragent.model.Outreach;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface OutreachRepository extends JpaRepository<Outreach, Long> {

    Optional<Outreach> findBySchedulingToken(String schedulingToken);

    Optional<Outreach> findByCandidateId(Long candidateId);

    boolean existsByCandidateId(Long candidateId);

    // Tokens expired before a given time — for cleanup jobs
    List<Outreach> findByTokenExpiresAtBefore(LocalDateTime cutoff);

    // Emails that were sent but never opened
    List<Outreach> findByEmailSentAtIsNotNullAndOpenedAtIsNull();
}
