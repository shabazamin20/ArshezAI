package com.hragent.dto.requisition;

import java.util.List;

// All fields are nullable — only non-null values are applied (patch semantics).
public record UpdateRequisitionRequest(
        String title,
        String description,
        List<String> skills,
        Integer minExperienceYears,
        String location,
        String workMode,    // REMOTE | HYBRID | ONSITE
        String status       // DRAFT | ACTIVE | CLOSED
) {}
