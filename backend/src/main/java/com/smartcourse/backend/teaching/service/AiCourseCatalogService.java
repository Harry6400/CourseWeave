package com.smartcourse.backend.teaching.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiCourseCatalogDraft;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AiCourseCatalogService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DEFAULT_ERROR_MESSAGE = "AI 大纲识别失败，请重试";

    private final AiChatService aiChatService;
    private final TeachingClassRepository teachingClassRepository;

    public AiCourseCatalogService(
            AiChatService aiChatService,
            TeachingClassRepository teachingClassRepository
    ) {
        this.aiChatService = aiChatService;
        this.teachingClassRepository = teachingClassRepository;
    }

    public AiCourseCatalogDraft generateDraft(Long courseId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "请先上传大纲文件");
        }

        teachingClassRepository.findById(courseId)
                .orElseThrow(() -> new BusinessException(404, "课程不存在"));

        var material = MaterialText.read(file);
        AiChatService.requireSafe(material.context());
        var parts = material.batches();
        var nodes = new ArrayList<AiCourseCatalogDraft.Node>();
        int i = 0;
        for (var part : parts) {
            var draft = parseDraft(aiChatService.generateCourseCatalogDraft(part.context()));
            if (parts.size() == 1) return draft;
            String prefix = (++i) + "-";
            for (var n : draft.nodes()) nodes.add(new AiCourseCatalogDraft.Node(n.title(), n.nodeType(),
                    prefix + n.code(), n.parentCode() == null ? null : prefix + n.parentCode(), n.knowledgePoints()));
        }
        return new AiCourseCatalogDraft(nodes);
    }

    private AiCourseCatalogDraft parseDraft(String raw) {
        try {
            JsonNode root = MAPPER.readTree(stripCodeFence(raw));
            JsonNode nodesNode = root.path("nodes");
            if (!nodesNode.isArray() || nodesNode.isEmpty()) {
                throw new BusinessException(500, DEFAULT_ERROR_MESSAGE);
            }

            Map<String, AiCourseCatalogDraft.Node> nodesByCode = new LinkedHashMap<>();
            for (JsonNode node : nodesNode) {
                String code = node.path("code").asText("").trim();
                String type = node.path("nodeType").asText("");
                String title = node.path("title").asText("").strip();
                if (title.isBlank() || !("章".equals(type) || "节".equals(type))) {
                    throw new BusinessException(422, "目录必须提供标题和章、节类型，请检查模型输出");
                }
                if (code.isBlank() || nodesByCode.containsKey(code)) {
                    throw new BusinessException(500, DEFAULT_ERROR_MESSAGE);
                }

                List<String> knowledgePoints = new ArrayList<>();
                JsonNode pointsNode = node.path("knowledgePoints");
                if (pointsNode.isArray()) {
                    for (JsonNode point : pointsNode) {
                        String value = point.asText("").trim();
                        if (!value.isBlank() && !knowledgePoints.contains(value)) {
                            knowledgePoints.add(value);
                        }
                    }
                }

                nodesByCode.put(code, new AiCourseCatalogDraft.Node(
                        title,
                        type,
                        code,
                        trimToNull(node.path("parentCode").asText("")),
                        knowledgePoints
                ));
            }

            for (var item : nodesByCode.values()) {
                var parent = nodesByCode.get(item.parentCode());
                if ("章".equals(item.nodeType()) ? item.parentCode() != null
                        : parent == null || !"章".equals(parent.nodeType())) {
                    throw new BusinessException(422, "目录章节层级无效，未导入");
                }
            }
            return new AiCourseCatalogDraft(new ArrayList<>(nodesByCode.values()));
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(500, DEFAULT_ERROR_MESSAGE);
        }
    }

    private String stripCodeFence(String raw) {
        String trimmed = trimToEmpty(raw);
        if (trimmed.startsWith("```")) {
            int firstLineBreak = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstLineBreak >= 0 && lastFence > firstLineBreak) {
                return trimmed.substring(firstLineBreak + 1, lastFence).trim();
            }
        }
        return trimmed;
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private String trimToNull(String value) {
        String trimmed = trimToEmpty(value);
        return trimmed.isEmpty() ? null : trimmed;
    }
}
