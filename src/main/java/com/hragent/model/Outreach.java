package com.hragent.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@Entity
@Table(name = "outreach")
public class Outreach {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "candidate_id", nullable = false)
    private Candidate candidate;

    @Column(nullable = false, unique = true, length = 36)
    private String schedulingToken;

    @Column(nullable = false)
    private LocalDateTime tokenExpiresAt;

    @Column
    private LocalDateTime emailSentAt;

    @Column
    private LocalDateTime openedAt;
}
