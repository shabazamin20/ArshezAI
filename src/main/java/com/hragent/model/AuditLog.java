package com.hragent.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@Entity
@Table(name = "audit_log")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String entityType;

    @Column(nullable = false, length = 100)
    private String entityId;

    @Column(nullable = false, length = 100)
    private String action;

    @Column(length = 200)
    private String actor;

    @Column(name = "details_json", columnDefinition = "json")
    private String detailsJson;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static AuditLog of(String entityType, Long entityId,
                              String action, String actor, String detailsJson) {
        AuditLog log = new AuditLog();
        log.entityType = entityType;
        log.entityId = String.valueOf(entityId);
        log.action = action;
        log.actor = actor;
        log.detailsJson = detailsJson;
        return log;
    }
}
