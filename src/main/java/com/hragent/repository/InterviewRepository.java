package com.hragent.repository;

import com.hragent.model.Interview;
import com.hragent.model.enums.InterviewStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface InterviewRepository extends JpaRepository<Interview, Long> {

    Optional<Interview> findByCandidateId(Long candidateId);

    List<Interview> findByStatus(InterviewStatus status);

    List<Interview> findByStatusOrderBySlotStartAsc(InterviewStatus status);

    List<Interview> findBySlotStartBetween(LocalDateTime from, LocalDateTime to);

    Optional<Interview> findByGoogleCalendarEventId(String eventId);

    boolean existsByCandidateId(Long candidateId);

    // For the recruiter dashboard calendar view — all CONFIRMED interviews for a recruiter
    @Query("SELECT i FROM Interview i WHERE i.candidate.requisition.recruiter.id = :recruiterId " +
           "AND i.status = 'CONFIRMED' ORDER BY i.slotStart ASC")
    List<Interview> findConfirmedByRecruiterId(@Param("recruiterId") Long recruiterId);

    // For the reminder scheduler — CONFIRMED interviews where 24h reminder not yet sent
    @Query("SELECT i FROM Interview i WHERE i.status = 'CONFIRMED' " +
           "AND i.reminder24hSent = false AND i.slotStart BETWEEN :from AND :to")
    List<Interview> findDueFor24hReminder(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    // For the reminder scheduler — CONFIRMED interviews where 1h reminder not yet sent
    @Query("SELECT i FROM Interview i WHERE i.status = 'CONFIRMED' " +
           "AND i.reminder1hSent = false AND i.slotStart BETWEEN :from AND :to")
    List<Interview> findDueFor1hReminder(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
