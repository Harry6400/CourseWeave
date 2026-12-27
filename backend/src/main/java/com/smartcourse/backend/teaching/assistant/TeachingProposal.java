package com.smartcourse.backend.teaching.assistant;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name="teaching_proposal", uniqueConstraints=@UniqueConstraint(
        columnNames={"teacher_id","course_id","request_key"}))
class TeachingProposal {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    @Column(name="teacher_id", nullable=false) Long teacherId;
    @Column(name="course_id", nullable=false) Long courseId;
    @Column(name="request_key",nullable=false,length=64) String requestKey;
    Long grantId;
    @Column(nullable=false,length=64) String originalHash;
    @Column(nullable=false,length=160) String title;
    @Column(nullable=false,length=24) String kind;
    @Column(nullable=false,length=24) String state;
    Long classId;
    Long graphVersion;
    Long referenceId;
    @Column(length=64, unique=true) String taskBinding;
    long revision;
    Instant changedAt;
    @Column(columnDefinition="longtext") String content;
    @Column(columnDefinition="longtext") String history;

    protected TeachingProposal() {}
}
