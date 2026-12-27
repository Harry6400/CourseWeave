package com.smartcourse.backend.teaching.dto;

import java.util.List;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateResourceRequest;

public final class EditionRequests {
    private EditionRequests() {}
    public record Check(Long version, List<Integer> positions, String purpose) {}
    public record ReadCitation(Long courseId, Long classId, Long graphVersion, Long nodeId,
                               Integer revision, Long version) {}
    public record Upload(Long courseId, String resourceTitle, String resourceType, Long previousId, Long previousVersion,
                         Long catalogNodeId, List<Long> audience, List<Long> knowledgeNodeIds, Integer durationSeconds,
                         boolean downloadEnabled, Boolean draft, String seriesVersion, boolean keepScope) {}
    public record Edit(Long version, List<Long> audience, UpdateResourceRequest metadata, Boolean draft, String seriesVersion, Boolean keepScope) {}
    public record Adopt(String seriesVersion, List<Long> classIds) {}
}
