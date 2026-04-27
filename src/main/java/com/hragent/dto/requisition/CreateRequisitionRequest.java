package com.hragent.dto.requisition;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

public record CreateRequisitionRequest(
        @NotBlank(message = "Title is required")
        String title,

        @NotBlank(message = "Description is required")
        String description,

        List<String> skills,            // e.g. ["Java", "Spring Boot", "MySQL"]
        Integer minExperienceYears,     // nullable
        String location,                // nullable
        String workMode                 // REMOTE | HYBRID | ONSITE — nullable
) {}
