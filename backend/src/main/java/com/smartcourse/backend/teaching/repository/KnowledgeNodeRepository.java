package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.entity.KnowledgeNode;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KnowledgeNodeRepository extends JpaRepository<KnowledgeNode, Long> {
    @org.springframework.data.jpa.repository.Query("select n.courseId from KnowledgeNode n where n.id = ?1 and n.deleted = false")
    java.util.Optional<Long> courseOf(Long nodeId);

    long countByCourseIdAndNodeNameAndStatusAndDeletedFalse(Long courseId, String nodeName, String status);

    default Long courseForNode(Long nodeId) { return courseOf(nodeId).orElse(null); }

    List<KnowledgeNode> findByDeletedFalse();

    List<KnowledgeNode> findByCourseIdAndDeletedFalse(Long courseId);

    List<KnowledgeNode> findByCourseIdAndNodeCodeAndDeletedFalse(Long courseId, String code);

    List<KnowledgeNode> findByCourseIdAndIdInAndDeletedFalseAndStatusOrderById(
            Long courseId, List<Long> ids, String status);

    List<KnowledgeNode> findByParentIdAndDeletedFalse(Long parentId);
}
