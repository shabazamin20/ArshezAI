package com.hragent.model;

import com.hragent.model.enums.CandidateStatus;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@Entity
@Table(name = "candidates")
public class Candidate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requisition_id", nullable = false)
    private JobRequisition requisition;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 200)
    private String email;

    @Column(length = 50)
    private String phone;

    @Column(length = 500)
    private String profileUrl;

    @Column(length = 64)
    private String source;

    @Column(name = "raw_profile_json", columnDefinition = "json")
    private String rawProfileJson;

    @Column
    private Integer gradeScore;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String gradeReasoning;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private CandidateStatus status = CandidateStatus.SOURCED;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;
}
