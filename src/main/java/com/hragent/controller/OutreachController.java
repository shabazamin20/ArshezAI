package com.hragent.controller;

import com.hragent.dto.ApiResponse;
import com.hragent.service.OutreachService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
public class OutreachController {

    private final OutreachService outreachService;

    /**
     * Send outreach email to a single approved candidate.
     * POST /api/candidates/{id}/send-outreach
     */
    @PostMapping("/api/candidates/{id}/send-outreach")
    public ResponseEntity<ApiResponse<Map<String, String>>> sendOutreach(
            @PathVariable Long id, Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        outreachService.sendOutreach(id, recruiterId);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("message", "Outreach email sent")));
    }

    /**
     * Send outreach to all APPROVED candidates in a requisition.
     * POST /api/requisitions/{id}/send-all-approved
     */
    @PostMapping("/api/requisitions/{id}/send-all-approved")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> sendAllApproved(
            @PathVariable Long id, Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        Map<String, Integer> result = outreachService.sendAllApproved(id, recruiterId);
        return ResponseEntity.ok(ApiResponse.ok(result));
    }
}
