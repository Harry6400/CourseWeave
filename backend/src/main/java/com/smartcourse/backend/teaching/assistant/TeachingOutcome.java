package com.smartcourse.backend.teaching.assistant;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name="teaching_outcome",uniqueConstraints=@UniqueConstraint(columnNames={"proposal_id","observation_key"}))
class TeachingOutcome {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    @Column(name="proposal_id",nullable=false) Long proposalId;
    @Column(name="observation_key",nullable=false,length=64) String observationKey;
    @Column(columnDefinition="longtext") String counts;
    Instant receivedAt;

    protected TeachingOutcome() {}
}
