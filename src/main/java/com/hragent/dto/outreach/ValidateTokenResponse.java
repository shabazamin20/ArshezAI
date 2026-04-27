package com.hragent.dto.outreach;

public record ValidateTokenResponse(
        boolean valid,
        String reason,          // "valid", "expired", "not_found", "already_used"
        String candidateName,
        String jobTitle,
        Long candidateId,
        Long requisitionId
) {
    public static ValidateTokenResponse valid(String candidateName, String jobTitle,
                                              Long candidateId, Long requisitionId) {
        return new ValidateTokenResponse(true, "valid", candidateName, jobTitle, candidateId, requisitionId);
    }

    public static ValidateTokenResponse invalid(String reason) {
        return new ValidateTokenResponse(false, reason, null, null, null, null);
    }
}
