package com.smartcourse.backend.common;

import java.util.List;

/** The task writer and teaching provider share one transaction and one locked graph version. */
public interface TaskKnowledge {
    record Confirmed(Long referenceId, List<Long> nodeIds) {}

    Confirmed confirmForTask(String authorization, Long courseId, Long classId,
                             Long graphVersion, List<Long> knowledgeNodeIds);
}
