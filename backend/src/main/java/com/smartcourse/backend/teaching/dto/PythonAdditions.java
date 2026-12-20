package com.smartcourse.backend.teaching.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;

/** The browser selects stable template codes. Only the server resolves graph IDs and writes a plan. */
public final class PythonAdditions {
    private PythonAdditions() {}

    @Schema(name = "PythonAdditionSelection")
    public record Selection(Long courseId, Long expectedVersion, List<String> codes) {}
    public record Confirmation(Long courseId, Long expectedVersion, List<String> codes, String fingerprint) {}
    public enum Status { MISSING, EXISTING, CONFLICT }

    public record Item(String code, String name, String description, String difficulty, String parentCode,
                       Status status, String reason, Long existingId) {}
    public record Link(String sourceCode, String targetCode, String relationType) {}
    public record Blocked(String sourceCode, String targetCode, String relationType, String reason) {}
    @Schema(name = "PythonAdditionPreview")
    public record Preview(long courseId, long graphVersion, String fingerprint, List<Item> items,
                          List<String> addedCodes, List<String> requiredCodes, List<Link> links,
                          List<Blocked> blocked) {}
    @Schema(name = "PythonAdditionReceipt")
    public record Receipt(long courseId, long graphVersion, int addedNodes, int addedEdges,
                          Map<String, Long> nodeIds) {}
}
