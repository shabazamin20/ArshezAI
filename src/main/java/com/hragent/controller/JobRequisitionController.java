package com.hragent.controller;

import com.hragent.dto.ApiResponse;
import com.hragent.dto.requisition.CreateRequisitionRequest;
import com.hragent.dto.requisition.RequisitionResponse;
import com.hragent.dto.requisition.UpdateRequisitionRequest;
import com.hragent.service.JobRequisitionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * All endpoints here are authenticated (enforced by SecurityConfig).
 * Every query is automatically scoped to the calling recruiter —
 * a recruiter can never see or modify another recruiter's requisitions.
 */
@RestController
@RequestMapping("/api/requisitions")
@RequiredArgsConstructor
public class JobRequisitionController {

    private final JobRequisitionService service;

    @PostMapping
    public ResponseEntity<ApiResponse<RequisitionResponse>> create(
            @Valid @RequestBody CreateRequisitionRequest req,
            Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.ok(service.create(recruiterId, req)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<RequisitionResponse>>> list(Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok(service.listMine(recruiterId)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<RequisitionResponse>> get(
            @PathVariable Long id, Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok(service.getById(recruiterId, id)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<RequisitionResponse>> update(
            @PathVariable Long id,
            @RequestBody UpdateRequisitionRequest req,
            Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok(service.update(recruiterId, id, req)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable Long id, Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        service.delete(recruiterId, id);
        return ResponseEntity.ok(ApiResponse.ok());
    }
}
