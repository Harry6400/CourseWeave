package com.smartcourse.backend.teaching.dto;

import java.util.List;
import java.util.Map;

public final class StudioRequests {
    private StudioRequests() {}
    public record Save(Long revision, Map<String,Object> content) {}
    public record Memory(Long revision, String mode, String preference) {}
    public record Trial(String text, String before, String after) {}
    public record EvidenceQuery(Long revision, String task, Long knowledgeNodeId) {}
    public record Prompt(String topic, String goal, boolean includeMemory, Long revision, Long graphVersion) {}
    public record Design(Long revision, Long graphVersion, List<Long> knowledgeNodeIds, List<Long> resourceIds,
                         String type, String title, String goal, String statement, String aiPolicy,
                         String startAt, String dueAt, String probes) {}
}
