package com.smartcourse.backend.teaching.assistant;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "teaching_assistant_grant",
        indexes = @Index(name="ix_assistant_grant_course",columnList="teacher_id,course_id"))
class AssistantGrant {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    @Column(name="teacher_id", nullable=false) Long teacherId;
    @Column(name="course_id", nullable=false) Long courseId;
    @Column(nullable=false, unique=true, length=64) String fingerprint;
    @Column(nullable=false, length=60) String label;
    boolean drafts;
    Instant expiresAt;
    Instant revokedAt;

    protected AssistantGrant() {}
}
