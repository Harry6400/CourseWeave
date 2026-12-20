package com.smartcourse.backend.teaching.knowledge;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** A deletion receipt contains only original identifiers. The graph rows themselves are soft-deleted. */
@Entity
@Table(name = "teaching_graph_removal", indexes = @Index(name = "idx_graph_removal_course",
        columnList = "course_id,teacher_id,restored_version,id"))
class GraphRemoval {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;
    @Column(name="course_id", nullable=false)
    Long courseId;
    @Column(name="teacher_id", nullable=false)
    Long teacherId;
    Long nodeId;
    @Column(nullable=false, length=320)
    String label;
    @Column(columnDefinition="longtext", nullable=false)
    String edgeIds;
    int edgeCount;
    long removedVersion;
    @Column(name="restored_version")
    Long restoredVersion;
    // Only primary containment edges reattach a branch. Earlier receipts are concept-only.
    Boolean structural;
    Instant removedAt;

    protected GraphRemoval() {}

    GraphRemoval(long courseId, long teacherId, long version, Long nodeId, String label, List<Long> edges) {
        this.courseId = courseId;
        this.teacherId = teacherId;
        this.removedVersion = version;
        this.removedAt = Instant.now();
        this.label = label;
        this.nodeId = nodeId;
        this.edgeIds = edges.stream().map(String::valueOf).collect(Collectors.joining(","));
        this.edgeCount = edges.size();
    }

    List<Long> ids() {
        return edgeIds.isEmpty() ? List.of() : Arrays.stream(edgeIds.split(",")).map(Long::valueOf).toList();
    }
}
