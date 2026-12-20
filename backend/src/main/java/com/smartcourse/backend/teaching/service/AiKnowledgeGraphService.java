package com.smartcourse.backend.teaching.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.util.*;
import java.util.function.IntConsumer;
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
        return generateDraft(courseId, file, "");
    }

    public AiKnowledgeGraphDraft generateDraft(Long courseId, MultipartFile file, String guidance) {
        return generate(prepare(courseId, file, guidance), ignored -> {});
    }

    record Prepared(String course, String guidance, List<MaterialText> parts, int size) {}

    boolean configured() { return aiChatService.graphModelConfigured(); }

    Prepared prepare(Long courseId, MultipartFile file, String guidance) {
        TeachingClass course = teachingClassRepository.findById(courseId)
                .orElseThrow(() -> new BusinessException(404, "课程不存在"));
        String focus = guidance == null ? "" : guidance.strip();
        if (focus.length() > 500) throw new BusinessException(400, "教学侧重最多 500 字");
        AiChatService.requireSafe(focus);
        var source = MaterialText.read(file);
        String context = source.context();
        AiChatService.requireSafe(context);
        return new Prepared(resolveCourseName(course), focus, List.copyOf(source.batches()), context.length());
    }

    AiKnowledgeGraphDraft generate(Prepared input, IntConsumer checkpoint) {
        var batches = new GraphBatches();
        int completed = 0;
        checkpoint.accept(0);
        for (var material : input.parts()) {
            String context = "课程主题：" + input.course() + "\n材料正文：\n" + material.context();
            String raw = input.guidance().isBlank()
                    ? aiChatService.generateKnowledgeGraphDraft(context)
                    : aiChatService.generateKnowledgeGraphDraft(context, input.guidance());
            var draft = parseDraft(raw, material);
            if (input.parts().size() == 1) {
                checkpoint.accept(1);
                return draft;
            }
            batches.add(++completed, draft);
            checkpoint.accept(completed);
        }
        return batches.finish();
    }

    private void checkCycles(Map<String, List<String>> successors, String code,
                                    Set<String> visiting, Set<String> checked) {
        if (checked.contains(code)) return;
        if (!visiting.add(code)) throw new BusinessException(422, "先修或包含关系形成循环，未导入");
        for (String next : successors.getOrDefault(code, List.of())) {
            checkCycles(successors, next, visiting, checked);
        }
        visiting.remove(code);
        checked.add(code);
    }

    private AiKnowledgeGraphDraft parseDraft(String raw, MaterialText material) {
        try {
            JsonNode root = MAPPER.readTree(stripCodeFence(raw));
            JsonNode nodesNode = root.path("nodes");
            JsonNode edgesNode = root.path("edges");
            if (!nodesNode.isArray() || nodesNode.isEmpty() || nodesNode.size() > 150
                    || !edgesNode.isArray() || edgesNode.size() > 1800) {
                throw new BusinessException(500, DEFAULT_ERROR_MESSAGE);
            }

            Map<String, AiKnowledgeGraphDraft.Node> nodesByCode = new LinkedHashMap<>();
            for (JsonNode node : nodesNode) {
                String code = node.path("code").asText("").trim();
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

            for (var item : nodesByCode.values()) {
                if (item.parentCode() == null) continue;
                var parent = nodesByCode.get(item.parentCode());
                if (parent == null || parent.level() >= item.level()) {
                    throw new BusinessException(422, "知识点父级缺失或层级冲突，未导入");
                }
            }
            Map<String, List<String>> successors = new HashMap<>();
            Map<String, List<String>> children = new HashMap<>();
            record Link(String source, String target, String type) {}
            Set<Link> seen = new HashSet<>();
            List<AiKnowledgeGraphDraft.Edge> edges = new ArrayList<>();
            for (JsonNode edge : edgesNode) {
                String sourceCode = edge.path("sourceCode").asText("").trim();
                String targetCode = edge.path("targetCode").asText("").trim();
                String type = edge.path("relationType").asText("");
                if (sourceCode.equals(targetCode) || !nodesByCode.containsKey(sourceCode)
                        || !nodesByCode.containsKey(targetCode)
                        || !Set.of("CONTAINS", "PREREQUISITE", "RELATED", "EXPLAINS").contains(type)) {
                    throw new BusinessException(422, "知识关系类型或端点无效，未导入");
                }
                if (!seen.add(new Link(sourceCode, targetCode, type))) {
                    throw new BusinessException(422, "知识关系重复，未导入");
                }
                if ("CONTAINS".equals(type)) {
                    children.computeIfAbsent(sourceCode, k -> new ArrayList<>()).add(targetCode);
                } else if ("PREREQUISITE".equals(type)) {
                    successors.computeIfAbsent(sourceCode, k -> new ArrayList<>()).add(targetCode);
                }

                edges.add(new AiKnowledgeGraphDraft.Edge(
                        sourceCode,
                        targetCode,
                        type,
                        Math.min(999, Math.max(1, edge.path("weight").asInt(1)))
                ));
            }

            // Include implicit parent links in both the preview and the cycle check.
            for (var item : nodesByCode.values()) {
                if (item.parentCode() != null && seen.add(new Link(item.parentCode(), item.code(), "CONTAINS"))) {
                    children.computeIfAbsent(item.parentCode(), k -> new ArrayList<>()).add(item.code());
                    edges.add(new AiKnowledgeGraphDraft.Edge(item.parentCode(), item.code(), "CONTAINS", 1));
                }
            }
            for (var links : List.of(successors, children)) {
                Set<String> checked = new HashSet<>();
                for (String code : links.keySet()) checkCycles(links, code, new HashSet<>(), checked);
            }
            return new AiKnowledgeGraphDraft(new ArrayList<>(nodesByCode.values()), edges);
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
