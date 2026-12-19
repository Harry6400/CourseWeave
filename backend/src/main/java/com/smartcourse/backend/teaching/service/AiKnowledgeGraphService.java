package com.smartcourse.backend.teaching.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AiKnowledgeGraphService {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DEFAULT_ERROR_MESSAGE = "AI 图谱结构无效，未导入";
    private final AiChatService aiChatService;
    private final TeachingClassRepository teachingClassRepository;

    public AiKnowledgeGraphService(AiChatService aiChatService, TeachingClassRepository teachingClassRepository) {
        this.aiChatService = aiChatService;
        this.teachingClassRepository = teachingClassRepository;
    }

    public AiKnowledgeGraphDraft generateDraft(Long courseId, MultipartFile file) {
        TeachingClass course = teachingClassRepository.findById(courseId)
                .orElseThrow(() -> new BusinessException(404, "课程不存在"));
        MaterialText material = MaterialText.read(file);
        String context = "课程主题：" + resolveCourseName(course) + "\n材料正文：\n" + material.context();
        return parseDraft(aiChatService.generateKnowledgeGraphDraft(context), material);
    }

    private AiKnowledgeGraphDraft parseDraft(String raw, MaterialText material) {
        try {
            JsonNode root = MAPPER.readTree(stripCodeFence(raw));
            JsonNode nodesNode = root.path("nodes");
            JsonNode edgesNode = root.path("edges");
            if (!nodesNode.isArray() || nodesNode.isEmpty() || nodesNode.size() > 150 || !edgesNode.isArray()) {
                throw new BusinessException(500, DEFAULT_ERROR_MESSAGE);
            }

            Map<String, AiKnowledgeGraphDraft.Node> nodesByCode = new LinkedHashMap<>();
            for (JsonNode node : nodesNode) {
                String code = node.path("code").asText("").strip();
                String name = node.path("name").asText("").strip();
                if (code.isBlank() || code.length() > 64 || name.isBlank() || name.length() > 128
                        || nodesByCode.containsKey(code)) {
                    throw new BusinessException(500, DEFAULT_ERROR_MESSAGE);
                }

                String quote = MaterialText.normalize(node.path("quote").asText(""));
                String parentCode = trimToNull(node.path("parentCode").asText(""));
                nodesByCode.put(code, new AiKnowledgeGraphDraft.Node(
                        name,
                        code,
                        trimToEmpty(node.path("description").asText("")),
                        normalizeDifficulty(node.path("difficulty").asText("基础")),
                        Math.max(0, node.path("level").asInt(0)),
                        parentCode,
                        material.verify(node.path("sourceIndex").asInt(0), quote),
                        quote
                ));
            }

            var graph = new GraphRules<String>();
            List<AiKnowledgeGraphDraft.Edge> edges = new ArrayList<>();
            for (JsonNode edge : edgesNode) {
                String source = edge.path("sourceCode").asText("").strip();
                String target = edge.path("targetCode").asText("").strip();
                String type = GraphRules.type(edge.path("relationType").asText(""));
                if (!nodesByCode.containsKey(source) || !nodesByCode.containsKey(target)) {
                    throw new BusinessException(422, "知识关系端点无效，未导入");
                }
                graph.add(source, target, type);
                edges.add(new AiKnowledgeGraphDraft.Edge(source, target, type,
                        Math.min(999, Math.max(1, edge.path("weight").asInt(1)))));
            }
            // Accept parentCode, an explicit containment edge, or both if they agree.
            // Normalize before preview so the teacher sees precisely what would be imported.
            for (var item : nodesByCode.values()) {
                String parent = item.parentCode();
                if (parent == null || parent.equals(graph.parent(item.code()))) continue;
                if (!nodesByCode.containsKey(parent) || graph.parent(item.code()) != null) {
                    throw new BusinessException(422, "知识点父级缺失或与包含关系冲突，未导入");
                }
                graph.add(parent, item.code(), GraphRules.CONTAINS);
                edges.add(new AiKnowledgeGraphDraft.Edge(parent, item.code(), GraphRules.CONTAINS, 1));
            }
            var normalized = nodesByCode.values().stream().map(n -> new AiKnowledgeGraphDraft.Node(
                    n.name(), n.code(), n.description(), n.difficulty(), graph.level(n.code()), graph.parent(n.code()),
                    n.location(), n.quote())).toList();
            return new AiKnowledgeGraphDraft(normalized, List.copyOf(edges));
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(500, DEFAULT_ERROR_MESSAGE);
        }
    }

    private String resolveCourseName(TeachingClass teachingClass) {
        String courseInfoJson = teachingClass.getCourseInfoJson();
        if (courseInfoJson == null || courseInfoJson.isBlank()) {
            return "未命名课程";
        }

        try {
            Map<String, Object> courseInfo = MAPPER.readValue(courseInfoJson, new TypeReference<>() {
            });
            Object courseName = courseInfo.get("courseName");
            return courseName == null ? "未命名课程" : String.valueOf(courseName);
        } catch (Exception ex) {
            return "未命名课程";
        }
    }

    private String normalizeDifficulty(String difficulty) {
        return switch (difficulty) {
            case "入门", "基础", "进阶", "综合" -> difficulty;
            default -> "基础";
        };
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
