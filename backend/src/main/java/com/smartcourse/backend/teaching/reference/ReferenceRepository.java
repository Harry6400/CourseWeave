package com.smartcourse.backend.teaching.reference;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ReferenceRepository extends Repository<KnowledgeReference, Long> {
    KnowledgeReference save(KnowledgeReference reference);
    Optional<KnowledgeReference> findByFingerprint(String fingerprint);
    Optional<KnowledgeReference> findByIdAndCourseIdAndTeacherId(Long id, Long courseId, Long teacherId);

    // Cursor pagination. Keep full text out of the list query.
    @Query("""
            select new com.smartcourse.backend.teaching.reference.ReferenceSummary(
                r.id, r.classId, r.className, r.graphVersion, r.nodeCount, r.createdAt)
            from KnowledgeReference r where r.courseId = ?1 and r.teacherId = ?2 and r.id < ?3
            order by r.id desc
            """)
    List<ReferenceSummary> history(Long courseId, Long teacherId, Long before, Pageable page);
}
