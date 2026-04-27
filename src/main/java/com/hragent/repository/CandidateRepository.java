package com.hragent.repository;

import com.hragent.model.Candidate;
import com.hragent.model.enums.CandidateStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CandidateRepository extends JpaRepository<Candidate, Long> {

    List<Candidate> findByRequisitionId(Long requisitionId);

    List<Candidate> findByRequisitionIdOrderByGradeScoreDesc(Long requisitionId);

    List<Candidate> findByRequisitionIdAndStatus(Long requisitionId, CandidateStatus status);

    List<Candidate> findByStatus(CandidateStatus status);

    Optional<Candidate> findByEmail(String email);

    boolean existsByRequisitionIdAndEmail(Long requisitionId, String email);

    long countByRequisitionId(Long requisitionId);

    long countByRequisitionIdAndStatus(Long requisitionId, CandidateStatus status);

    @Query("SELECT c FROM Candidate c WHERE c.requisition.id = :reqId ORDER BY c.gradeScore DESC LIMIT :n")
    List<Candidate> findTopNByRequisitionId(@Param("reqId") Long requisitionId, @Param("n") int n);

    // All candidates across all requisitions belonging to a recruiter — for pipeline view
    @Query("SELECT c FROM Candidate c WHERE c.requisition.recruiter.id = :recruiterId ORDER BY c.updatedAt DESC")
    List<Candidate> findByRecruiterId(@Param("recruiterId") Long recruiterId);
}
