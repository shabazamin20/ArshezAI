package com.hragent.repository;

import com.hragent.model.JobRequisition;
import com.hragent.model.enums.RequisitionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface JobRequisitionRepository extends JpaRepository<JobRequisition, Long> {

    List<JobRequisition> findByRecruiterId(Long recruiterId);

    List<JobRequisition> findByRecruiterIdOrderByCreatedAtDesc(Long recruiterId);

    List<JobRequisition> findByStatus(RequisitionStatus status);

    List<JobRequisition> findByRecruiterIdAndStatus(Long recruiterId, RequisitionStatus status);

    long countByRecruiterId(Long recruiterId);
}
