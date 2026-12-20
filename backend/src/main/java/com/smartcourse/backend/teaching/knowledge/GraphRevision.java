package com.smartcourse.backend.teaching.knowledge;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "teaching_graph_revision")
class GraphRevision {
    @Id private Long courseId;
    private long revision;

    protected GraphRevision() {}
    GraphRevision(Long courseId) { this.courseId = courseId; }
    long current() { return revision; }
    void advance() { revision++; }
}
