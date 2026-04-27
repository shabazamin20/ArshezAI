package com.hragent.dto.interview;

import com.hragent.model.Interview;

import java.time.LocalDateTime;

/**
 * Lightweight interview summary returned to the recruiter dashboard calendar view.
 */
public record InterviewResponse(
        Long          id,
        String        candidateName,
        String        candidateEmail,
        String        requisitionTitle,
        LocalDateTime slotStart,
        LocalDateTime slotEnd,
        String        meetingLink,
        String        status
) {
    public static InterviewResponse from(Interview i) {
        return new InterviewResponse(
                i.getId(),
                i.getCandidate().getName(),
                i.getCandidate().getEmail(),
                i.getCandidate().getRequisition().getTitle(),
                i.getSlotStart(),
                i.getSlotEnd(),
                i.getMeetingLink(),
                i.getStatus().name()
        );
    }
}
