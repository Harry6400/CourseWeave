package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.entity.KnowledgeNode;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface KnowledgeNodeRepository extends JpaRepository<KnowledgeNode, Long> {
    // Resolve the lock key without loading a potentially stale entity into the persistence context.
    @Query("select n.courseId from KnowledgeNode n where n.id = ?1 and n.deleted = false")
    Long courseForNode(Long id);

    List<KnowledgeNode> findByDeletedFalse();

    List<KnowledgeNode> findByCourseIdAndDeletedFalse(Long courseId);

    List<KnowledgeNode> findByParentIdAndDeletedFalse(Long parentId);
}
