package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft.Edge;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft.Node;
import java.util.*;

/** Consolidate only unambiguous, identical titles from different batches. Never merge by model code. */
final class GraphBatches {
    private record Link(String from, String to, String type) {}
    private record Entry(Node node, String parentName) {}
    private final Map<String, Entry> byName = new LinkedHashMap<>();
    private final Map<Link, Edge> edges = new LinkedHashMap<>();

    void add(int batch, AiKnowledgeGraphDraft part) {
        Map<String, String> names = new HashMap<>();
        Set<String> local = new HashSet<>();
        for (var item : part.nodes()) {
            if (!local.add(item.name()))
                throw new BusinessException(409, "同一批次包含多个同名知识点，请区分含义后重试：" + item.name());
            names.put(item.code(), item.name());
        }
        for (var item : part.nodes()) {
            String parentName = names.get(item.parentCode());
            var known = byName.get(item.name());
            if (known == null) {
                String code = batch + "-" + item.code();
                if (code.length() > 64) throw new BusinessException(422, "分批知识点编码过长");
                byName.put(item.name(), new Entry(new Node(item.name(), code, item.description(), item.difficulty(),
                        item.level(), null, item.location(), item.quote()), parentName));
            } else if (!Objects.equals(parentName, known.parentName()) || !item.level().equals(known.node().level())) {
                throw new BusinessException(409, "不同批次对同名知识点的父级或层级有分歧，请分章核对：" + item.name());
            }
        }
        for (var e : part.edges()) {
            String source = byName.get(names.get(e.sourceCode())).node().code();
            String target = byName.get(names.get(e.targetCode())).node().code();
            edges.putIfAbsent(new Link(source, target, e.relationType()),
                    new Edge(source, target, e.relationType(), e.weight()));
        }
        if (byName.size() > 600 || edges.size() > 1800) throw new BusinessException(413, "提取结果过大，请分章处理");
    }

    AiKnowledgeGraphDraft finish() {
        var nodes = new ArrayList<Node>();
        for (var entry : byName.values()) {
            var n = entry.node();
            String parent = entry.parentName() == null ? null : byName.get(entry.parentName()).node().code();
            nodes.add(new Node(n.name(), n.code(), n.description(), n.difficulty(), n.level(), parent, n.location(), n.quote()));
        }
        // The import stage checks cycles against both the other batches and the stored course graph.
        return new AiKnowledgeGraphDraft(List.copyOf(nodes), List.copyOf(edges.values()));
    }
}
