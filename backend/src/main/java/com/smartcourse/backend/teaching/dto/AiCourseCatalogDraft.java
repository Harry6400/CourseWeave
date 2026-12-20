package com.smartcourse.backend.teaching.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record AiCourseCatalogDraft(
        List<Node> nodes
) {
    @Schema(name = "CourseCatalogDraftNode")
    public record Node(
            String title,
            String nodeType,
            String code,
            String parentCode,
            List<String> knowledgePoints
    ) {
    }
}
