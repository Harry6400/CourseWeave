package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface KnowledgeEdgeRepository extends JpaRepository<KnowledgeEdge, Long> {
    @Query("""
            select n.courseId from KnowledgeEdge e, KnowledgeNode n
            where e.id = ?1 and e.deleted = false and e.sourceNodeId = n.id and n.deleted = false
            """)
    Long courseForEdge(Long id);

    @Query("""
            select e from KnowledgeEdge e, KnowledgeNode s, KnowledgeNode t
            where e.deleted = false and s.deleted = false and t.deleted = false
              and s.id = e.sourceNodeId and t.id = e.targetNodeId
              and s.courseId = ?1 and t.courseId = ?1
            """)
    List<KnowledgeEdge> activeInCourse(Long courseId);

    List<KnowledgeEdge> findByDeletedFalse();
}
