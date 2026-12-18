package com.smartcourse.backend.assessment.lookup;

import com.smartcourse.backend.entity.KnowledgeNode;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface KnowledgeNodeLookup extends Repository<KnowledgeNode, Long> {
    List<KnowledgeNode> findAllById(Iterable<Long> ids);
    List<KnowledgeNode> findByCourseIdAndDeletedFalse(Long courseId);
}
