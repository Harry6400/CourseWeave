package com.smartcourse.backend.teaching.library;

import jakarta.persistence.*;
import java.time.Instant;

/** Immutable teaching material. No class observations, files, access URLs or model preferences. */
@Entity
@org.hibernate.annotations.Immutable
@Table(name = "teaching_lesson_snapshot", uniqueConstraints = {
        @UniqueConstraint(name = "uq_lesson_content", columnNames = {"class_id", "fingerprint"})
}, indexes = @Index(name = "ix_lesson_history", columnList = "class_id,teacher_id,course_id,id"))
class LessonSnapshot {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;
    @Column(name = "course_id", nullable = false)
    Long courseId;
    @Column(name = "teacher_id", nullable = false)
    Long teacherId;
    @Column(name = "class_id", nullable = false)
    Long classId;
    @Column(nullable = false, length = 120)
    String title;
    @Column(nullable = false, length = 16)
    String taskType;
    @Column(nullable = false, length = 64)
    String fingerprint;
    long graphVersion;
    int edition;
    int fileCount;
    int chars;
    Instant savedAt;
    @Column(columnDefinition = "longtext", nullable = false)
    String topics;
    @Column(columnDefinition = "longtext", nullable = false)
    String document;

    protected LessonSnapshot() {}

    LessonSnapshot(long courseId, long classId, long teacherId, LessonContents contents) {
        this.courseId = courseId;
        this.classId = classId;
        this.teacherId = teacherId;
        this.title = contents.draft().title().strip();
        this.taskType = contents.draft().type();
        this.graphVersion = contents.draft().graphVersion();
        this.fileCount = contents.files().size();
        this.topics = LessonContents.encode(contents.topics().stream().map(LessonContents.Topic::name).toList());
        this.document = LessonContents.encode(contents);
        this.chars = document.length();
        this.fingerprint = LessonContents.fingerprint(document);
        this.savedAt = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    }
}
