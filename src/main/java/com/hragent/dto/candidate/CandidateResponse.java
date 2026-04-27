package com.hragent.dto.candidate;

import com.hragent.model.Candidate;

import java.time.LocalDateTime;

public record CandidateResponse(
        Long id,
        Long requisitionId,
        String name,
        String email,
        String phone,
        String profileUrl,
        String source,
        Integer gradeScore,
        String gradeReasoning,
        String status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static CandidateResponse from(Candidate c) {
        return new CandidateResponse(
                c.getId(),
                c.getRequisition().getId(),
                c.getName(),
                c.getEmail(),
                c.getPhone(),
                c.getProfileUrl(),
                c.getSource(),
                c.getGradeScore(),
                c.getGradeReasoning(),
                c.getStatus().name(),
                c.getCreatedAt(),
                c.getUpdatedAt()
        );
    }
}
