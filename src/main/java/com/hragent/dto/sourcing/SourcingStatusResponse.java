package com.hragent.dto.sourcing;

public record SourcingStatusResponse(
        Long requisitionId,
        long totalCandidates,
        long sourced,
        long approved,
        long contacted,
        long scheduled,
        long rejected,
        long declined,
        boolean gradingAvailable  // true when there are SOURCED candidates to grade
) {}
