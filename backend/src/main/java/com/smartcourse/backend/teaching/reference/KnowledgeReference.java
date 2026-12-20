package com.smartcourse.backend.teaching.reference;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.Immutable;

/** Append-only teaching evidence, never a task or a publication record. */
@Entity
@Immutable
@Table(name = "teaching_knowledge_reference", indexes = {
        @Index(name = "ix_teaching_ref_history", columnList = "course_id,teacher_id,id")
})
class KnowledgeReference {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "course_id", nullable = false)
    private Long courseId;
    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;
    @Column(name = "class_id", nullable = false)
    private Long classId;
    private String className;
    private long graphVersion;
    private int nodeCount;
    @Column(nullable = false, unique = true, length = 64)
    private String fingerprint;
    @Column(nullable = false, columnDefinition = "longtext")
    private String snapshot;
    private LocalDateTime createdAt;

    protected KnowledgeReference() {}

    KnowledgeReference(Long teacherId, ReferenceService.Selection selection, String fingerprint, String snapshot) {
        this.teacherId = teacherId;
        this.courseId = selection.courseId();
        this.classId = selection.classId();
        this.className = selection.className();
        this.graphVersion = selection.graphVersion();
        this.nodeCount = selection.nodes().size();
        this.fingerprint = fingerprint;
        this.snapshot = snapshot;
        this.createdAt = LocalDateTime.now();
    }

    Long id() { return id; }
    LocalDateTime createdAt() { return createdAt; }
    String snapshot() { return snapshot; }
}
