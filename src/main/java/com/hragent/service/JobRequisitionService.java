package com.hragent.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hragent.dto.requisition.CreateRequisitionRequest;
import com.hragent.dto.requisition.RequisitionResponse;
import com.hragent.dto.requisition.UpdateRequisitionRequest;
import com.hragent.exception.HrAgentException;
import com.hragent.model.JobRequisition;
import com.hragent.model.Recruiter;
import com.hragent.model.enums.RequisitionStatus;
import com.hragent.repository.JobRequisitionRepository;
import com.hragent.repository.RecruiterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobRequisitionService {

    private final JobRequisitionRepository requisitionRepository;
    private final RecruiterRepository recruiterRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public RequisitionResponse create(Long recruiterId, CreateRequisitionRequest req) {
        Recruiter recruiter = recruiterRepository.findById(recruiterId)
                .orElseThrow(() -> HrAgentException.notFound("Recruiter not found"));

        JobRequisition jreq = new JobRequisition();
        jreq.setRecruiter(recruiter);
        jreq.setTitle(req.title().strip());
        jreq.setDescription(req.description().strip());
        jreq.setRequirementsJson(toJson(req.skills(), req.minExperienceYears(),
                req.location(), req.workMode()));
        jreq.setStatus(RequisitionStatus.DRAFT);
        jreq = requisitionRepository.save(jreq);

        log.info("Requisition created: id={} title='{}' recruiterId={}", jreq.getId(), jreq.getTitle(), recruiterId);
        return toResponse(jreq);
    }

    @Transactional(readOnly = true)
    public List<RequisitionResponse> listMine(Long recruiterId) {
        return requisitionRepository.findByRecruiterIdOrderByCreatedAtDesc(recruiterId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public RequisitionResponse getById(Long recruiterId, Long id) {
        return toResponse(findAndVerifyOwner(recruiterId, id));
    }

    @Transactional
    public RequisitionResponse update(Long recruiterId, Long id, UpdateRequisitionRequest req) {
        JobRequisition jreq = findAndVerifyOwner(recruiterId, id);

        if (req.title() != null)       jreq.setTitle(req.title().strip());
        if (req.description() != null) jreq.setDescription(req.description().strip());

        // Rebuild requirements_json if any structured field is provided
        if (req.skills() != null || req.minExperienceYears() != null
                || req.location() != null || req.workMode() != null) {
            Requirements existing = fromJson(jreq.getRequirementsJson());
            jreq.setRequirementsJson(toJson(
                    req.skills()              != null ? req.skills()              : existing.skills(),
                    req.minExperienceYears()  != null ? req.minExperienceYears()  : existing.minExperienceYears(),
                    req.location()            != null ? req.location()            : existing.location(),
                    req.workMode()            != null ? req.workMode()            : existing.workMode()
            ));
        }

        if (req.status() != null) {
            jreq.setStatus(RequisitionStatus.valueOf(req.status()));
        }

        jreq = requisitionRepository.save(jreq);
        log.info("Requisition updated: id={} recruiterId={}", jreq.getId(), recruiterId);
        return toResponse(jreq);
    }

    @Transactional
    public void delete(Long recruiterId, Long id) {
        JobRequisition jreq = findAndVerifyOwner(recruiterId, id);
        requisitionRepository.delete(jreq);
        log.info("Requisition deleted: id={} recruiterId={}", id, recruiterId);
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private JobRequisition findAndVerifyOwner(Long recruiterId, Long id) {
        JobRequisition jreq = requisitionRepository.findById(id)
                .orElseThrow(() -> HrAgentException.notFound("Requisition", id));
        // IDOR guard: make sure this requisition belongs to the calling recruiter
        if (!jreq.getRecruiter().getId().equals(recruiterId)) {
            throw HrAgentException.notFound("Requisition", id); // 404 not 403 — don't leak existence
        }
        return jreq;
    }

    private RequisitionResponse toResponse(JobRequisition jreq) {
        Requirements r = fromJson(jreq.getRequirementsJson());
        return new RequisitionResponse(
                jreq.getId(),
                jreq.getTitle(),
                jreq.getDescription(),
                r.skills(),
                r.minExperienceYears(),
                r.location(),
                r.workMode(),
                jreq.getStatus().name(),
                jreq.getCreatedAt(),
                jreq.getUpdatedAt()
        );
    }

    private String toJson(List<String> skills, Integer minExp, String location, String workMode) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("skills", skills != null ? skills : List.of());
        map.put("minExperienceYears", minExp);
        map.put("location", location);
        map.put("workMode", workMode);
        try {
            return objectMapper.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private Requirements fromJson(String json) {
        if (json == null || json.isBlank()) return new Requirements(List.of(), null, null, null);
        try {
            Map<String, Object> map = objectMapper.readValue(json, new TypeReference<>() {});
            @SuppressWarnings("unchecked")
            List<String> skills = (List<String>) map.getOrDefault("skills", List.of());
            Integer minExp   = map.get("minExperienceYears") instanceof Integer i ? i : null;
            String location  = (String) map.get("location");
            String workMode  = (String) map.get("workMode");
            return new Requirements(skills, minExp, location, workMode);
        } catch (Exception e) {
            log.warn("Failed to parse requirements_json: {}", e.getMessage());
            return new Requirements(List.of(), null, null, null);
        }
    }

    private record Requirements(List<String> skills, Integer minExperienceYears,
                                 String location, String workMode) {}
}
