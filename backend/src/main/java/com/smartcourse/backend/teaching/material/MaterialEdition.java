package com.smartcourse.backend.teaching.material;

import jakarta.persistence.*;

@Entity
@Table(name="teaching_material_edition", indexes=@Index(name="ix_material_course", columnList="course_id"))
public class MaterialEdition {
    @Id Long id;
    @Column(name="course_id") Long courseId;
    Long previousId;
    @Column(name="original_key", length=96) String originalKey;
    int revision;
    int metadataChanges;
    @Column(columnDefinition="longtext") String audience;
    @Column(columnDefinition="longtext") String evidence;
    @Column(columnDefinition="longtext") String confirmed;
    @Column(columnDefinition="longtext") String changes;
    String purpose;
    // Null on pre-upgrade records. False distinguishes explicit deletion from superseded history.
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    Boolean retired;
    // Scope changes alone must not invalidate still-visible quotations in another classroom.
    Long citationVersion;
    @Version Long lockVersion;
}
