package com.smartcourse.backend.teaching.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record AiKnowledgeGraphDraft(
        List<Node> nodes,
        List<Edge> edges
) {
    @Schema(name = "KnowledgeGraphDraftNode")
    public record Node(
            String name,
            String code,
            String description,
            String difficulty,
            Integer level,
            String parentCode,
            String location,
            String quote
    ) {
    }

    public record Edge(
            String sourceCode,
            String targetCode,
            String relationType,
            Integer weight
    ) {
    }
}
