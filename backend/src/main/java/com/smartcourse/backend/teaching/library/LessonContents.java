package com.smartcourse.backend.teaching.library;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.ProbeCitation;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Allow-list shape for reusable teaching content. Class-only results stay in the notebook.
 * Read only after StudioService has checked the complete notebook against its regular schema.
 */
public record LessonContents(Draft draft, List<Topic> topics, List<File> files) {
    private static final ObjectMapper JSON = new ObjectMapper()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    public record Draft(String title, String type, String goal, String statement, String aiPolicy, String probes,
                        String startAt, String dueAt, long graphVersion, List<Long> knowledgeNodeIds,
                        List<Long> resourceIds, Plan plan,
                        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<ProbeCitation> citations) {}
    public record Plan(List<Coverage> coverage, Oral oral, Transfer transfer) {}
    public record Coverage(String goal, List<String> cells, boolean checked) {}
    public record Oral(String topic, List<String> questions) {}
    public record Transfer(String algorithm, List<String> scenes, List<String> columns, List<String> hints) {}
    public record Topic(long id, String name) {}
    public record File(long id, String title, int revision, Long metadataVersion) {}

    static Draft draft(Object input) {
        if (input == null) throw new BusinessException(400, "请先准备本次教案");
        try {
            return JSON.convertValue(input, Draft.class);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(400, "请核对教案内容和版本格式");
        }
    }

    static String encode(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("教案编码失败", ex);
        }
    }

    static <T> T decode(String source, Class<T> type) {
        try {
            return JSON.readValue(source, type);
        } catch (JsonProcessingException ex) {
            throw new BusinessException(409, "教案版本无法读取，请核对原始备份");
        }
    }

    static String fingerprint(String document) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(document.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
