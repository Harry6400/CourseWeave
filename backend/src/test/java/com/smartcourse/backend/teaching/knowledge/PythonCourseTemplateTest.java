package com.smartcourse.backend.teaching.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PythonCourseTemplateTest {
    private static final List<String> LESSON = List.of("变量与类型", "列表与字典", "文件读取", "数据框", "条件筛选", "缺失值",
            "多键连接", "数据去重", "分组聚合", "结果校验", "告警分析", "数据可视化");

    @Test
    void preservesLessonCodesAndDoesNotInventEvidence() {
        var plan = PythonMap.courseTemplate(91L);
        assertThat(plan.nodes()).hasSize(126);
        assertThat(plan.nodes().subList(0, LESSON.size())).extracting(KnowledgeNode::getNodeName)
                .containsExactlyElementsOf(LESSON);
        assertThat(plan.nodes()).extracting(KnowledgeNode::getNodeName).doesNotHaveDuplicates();
        for (int i = 0; i < plan.nodes().size(); i++) {
            var node = plan.nodes().get(i);
            assertThat(node.getId()).isEqualTo(-1L - i);
            if (i < 108)
                assertThat(node.getNodeCode()).isEqualTo(i < 96 ? "PY%02d".formatted(i + 1) : "PU%02d".formatted(i - 95));
            assertThat(node.getCourseId()).isEqualTo(91L);
            assertThat(node.getSourceType()).isEqualTo("TEMPLATE");
            assertThat(node.getStatus()).isEqualTo("CONFIRMED");
            assertThat(node.getSourceLocation()).isNull();
            assertThat(node.getSourceQuote()).isNull();
            assertThat(node.getCatalogNodeId()).isNull();
            assertThat(node.getDescription()).hasSizeGreaterThan(20);
            assertThat(node.getDifficulty()).isIn("入门", "基础", "进阶", "综合");
        }
        plan.nodes().get(0).setNodeName("局部修改");
        plan.edges().get(0).setSourceNodeId(0L);
        var second = PythonMap.courseTemplate(92L);
        assertThat(second.nodes().get(0).getNodeName()).isEqualTo("变量与类型");
        assertThat(second.nodes().get(0).getCourseId()).isEqualTo(92L);
        assertThat(second.edges().get(0).getSourceNodeId()).isNegative();
    }

    @Test
    void upgradesTheTwelveUnitCourseWithoutRecreatingItsNodesOrRelations() {
        var original = PythonMap.courseTemplate(91L);
        var existing = original.nodes().subList(0, 108);
        for (var node : existing) {
            node.setId(-node.getId());
            if (node.getParentId() != null) node.setParentId(-node.getParentId());
        }
        var currentLinks = original.edges().subList(0, 300);
        for (var edge : currentLinks) {
            edge.setId(-edge.getId());
            edge.setSourceNodeId(-edge.getSourceNodeId());
            edge.setTargetNodeId(-edge.getTargetNodeId());
        }
        var next = PythonMap.courseTemplate(91L);
        var codes = java.util.stream.IntStream.rangeClosed(1, 16).mapToObj(i -> "AI%02d".formatted(i)).toList();
        var update = PythonAdditionPlan.build(91L, 4L, codes, next.nodes(), next.edges(), existing, currentLinks);
        assertThat(update.additions()).hasSize(18);
        assertThat(update.additions()).filteredOn(a -> a.level() == 0)
                .extracting(a -> a.item().code()).containsExactly("PU13", "PU14");
        assertThat(update.links()).hasSize(45);
        assertThat(update.links()).allMatch(r -> r.link().targetCode().startsWith("AI"));
        assertThat(update.links()).anyMatch(r -> r.link().sourceCode().equals("PY91")
                && r.link().targetCode().equals("AI01"));
    }

    @Test
    void everyLeafHasOneMatchingParentAndAllPrerequisitesHaveAReason() {
        var plan = PythonMap.courseTemplate(91L);
        var nodes = plan.nodes().stream().collect(Collectors.toMap(KnowledgeNode::getId, Function.identity()));
        var byUnit = new HashMap<Long, Integer>();
        var prerequisites = new HashMap<Long, Set<Long>>();
        var tree = new HashMap<Long, Long>();
        var all = new HashMap<Long, Set<Long>>();
        var totals = new HashMap<String, Integer>();
        var ids = new HashSet<Long>();
        for (var link : plan.edges()) {
            long from = link.getSourceNodeId(), to = link.getTargetNodeId();
            assertThat(nodes).containsKeys(from, to);
            assertThat(link.getId()).isNegative();
            assertThat(ids.add(link.getId())).isTrue();
            assertThat(link.getSourceType()).isEqualTo("TEMPLATE");
            assertThat(all.computeIfAbsent(from, key -> new HashSet<>()).add(to)).isTrue();
            totals.merge(link.getRelationType(), 1, Integer::sum);
            if ("CONTAINS".equals(link.getRelationType())) {
                assertThat(tree.put(to, from)).isNull();
                assertThat(nodes.get(from).getLevel()).isZero();
                assertThat(nodes.get(from).getParentId()).isNull();
                assertThat(nodes.get(to).getLevel()).isOne();
                assertThat(nodes.get(to).getParentId()).isEqualTo(from);
                byUnit.merge(from, 1, Integer::sum);
            } else if ("PREREQUISITE".equals(link.getRelationType())) {
                assertThat(nodes.get(from).getLevel()).isOne();
                assertThat(nodes.get(to).getLevel()).isOne();
                prerequisites.computeIfAbsent(from, key -> new HashSet<>()).add(to);
            }
        }
        assertThat(totals).isEqualTo(Map.of("CONTAINS", 112, "PREREQUISITE", 179,
                "RELATED", 34, "EXPLAINS", 4, "APPLIES_TO", 16));
        assertThat(tree).hasSize(112);
        assertThat(byUnit).hasSize(14);
        assertThat(byUnit.values()).containsOnly(8);
        assertThat(reachable(prerequisites, -13L, null)).hasSize(111);
        for (long id : nodes.keySet()) assertThat(reachable(all, id, null)).doesNotContain(id);

        // A direct requirement must not duplicate a longer prerequisite path.
        for (var from : prerequisites.entrySet()) {
            for (long to : from.getValue()) {
                assertThat(reachable(prerequisites, from.getKey(), to))
                        .as("redundant prerequisite %s → %s", from.getKey(), to).doesNotContain(to);
            }
        }
        assertThat(prerequisites.get(-74L)).contains(-7L, -75L);
        assertThat(prerequisites.get(-7L)).contains(-93L, -10L);
        assertThat(prerequisites.get(-75L)).contains(-93L);
    }

    private static Set<Long> reachable(Map<Long, Set<Long>> graph, long start, Long skip) {
        var pending = new ArrayDeque<Long>();
        var seen = new HashSet<Long>();
        pending.add(start);
        while (!pending.isEmpty()) {
            long from = pending.remove();
            for (Long to : graph.getOrDefault(from, Set.of())) {
                if (from == start && to.equals(skip)) continue;
                if (seen.add(to)) pending.add(to);
            }
        }
        return seen;
    }

    @Test
    void syntheticDemoUsesTheActualTemplateWithPositiveIds() throws IOException {
        var plan = PythonMap.courseTemplate(91L);
        for (var n : plan.nodes()) {
            n.setId(-n.getId());
            if (n.getParentId() != null) n.setParentId(-n.getParentId());
        }
        for (KnowledgeEdge edge : plan.edges()) {
            edge.setId(-edge.getId());
            edge.setSourceNodeId(-edge.getSourceNodeId());
            edge.setTargetNodeId(-edge.getTargetNodeId());
        }
        var json = new ObjectMapper();
        byte[] body = json.writerWithDefaultPrettyPrinter().writeValueAsBytes(Map.of(
                "courseId", 91L, "graphVersion", 3L, "nodes", plan.nodes(), "edges", plan.edges()));
        var payload = json.readTree(body);
        assertThat(payload.path("nodes").get(6).path("nodeName").asText()).isEqualTo("多键连接");
        assertThat(payload.path("nodes").get(6).path("id").asLong()).isEqualTo(7L);
        assertThat(payload.path("nodes").get(6).path("parentId").asLong()).isEqualTo(105L);
        assertThat(payload.path("edges").size()).isEqualTo(345);

        // Normal test runs never write a fixture. A demo build can request a temporary JSON output.
        String requested = System.getProperty("teaching.exportTemplate");
        if (requested == null || requested.isBlank()) return;
        Path path = Path.of(requested).normalize();
        Path build = Path.of("target", "tmp").toAbsolutePath().normalize();
        Path temp = Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize();
        if (!path.isAbsolute() || !path.toString().endsWith(".json") || !(path.startsWith(build) || path.startsWith(temp))) {
            throw new IllegalArgumentException("请使用 target/tmp 或系统临时目录下的绝对 JSON 文件路径");
        }
        Files.createDirectories(path.getParent());
        Files.write(path, body);
    }
}
