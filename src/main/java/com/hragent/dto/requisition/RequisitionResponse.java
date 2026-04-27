package com.hragent.dto.requisition;

import java.time.LocalDateTime;
import java.util.List;

// What the frontend receives — never exposes raw entity fields.
// requirements_json is exploded into typed fields for easy consumption.
public record RequisitionResponse(
        Long id,
        String title,
        String description,
        List<String> skills,
        Integer minExperienceYears,
        String location,
        String workMode,
        String status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {}
