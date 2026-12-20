package com.smartcourse.backend.teaching.studio;

import jakarta.persistence.*;

@Entity
@Table(name="teaching_notebook")
class TeachingNotebook {
    @Id Long classId;
    Long courseId;
    Long teacherId;
    @Column(columnDefinition="longtext") String content;
    String preference;
    java.time.Instant expiresAt;
    @Version Long revision;
}
