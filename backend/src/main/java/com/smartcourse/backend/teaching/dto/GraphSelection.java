package com.smartcourse.backend.teaching.dto;

import com.smartcourse.backend.common.BusinessException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** A selection refers to one immutable server preview. Edge IDs are zero-based positions in its original list. */
public record GraphSelection(List<String> nodeCodes, List<Integer> edgeIndexes) {
    public static GraphSelection from(Object body) {
        if (!(body instanceof Map<?, ?> fields) || fields.size() != 2
                || !(fields.get("nodeCodes") instanceof List<?> rawCodes)
                || !(fields.get("edgeIndexes") instanceof List<?> rawIndexes)) {
            throw new BusinessException(400, "仅接受预览中的知识点编号和关系序号");
        }
        var codes = new ArrayList<String>();
        var indexes = new ArrayList<Integer>();
        for (var code : rawCodes) {
            if (!(code instanceof String text)) throw new BusinessException(400, "知识点编号必须为文本");
            codes.add(text);
        }
        for (var index : rawIndexes) {
            if (index instanceof Integer i) indexes.add(i);
            else if (index instanceof Long i && i >= 0 && i <= Integer.MAX_VALUE) indexes.add(i.intValue());
            else throw new BusinessException(400, "关系序号必须为整数");
        }
        return new GraphSelection(List.copyOf(codes), List.copyOf(indexes));
    }

    public AiKnowledgeGraphDraft select(AiKnowledgeGraphDraft draft) {
        if (nodeCodes == null || nodeCodes.isEmpty() || edgeIndexes == null) {
            throw new BusinessException(400, "请至少勾选一个知识点，并核对关系");
        }
        var codes = new HashSet<>(nodeCodes);
        var indexes = new HashSet<>(edgeIndexes);
        var nodes = draft.nodes().stream().filter(n -> codes.contains(n.code())).toList();
        if (nodes.size() != nodeCodes.size() || codes.size() != nodeCodes.size()
                || indexes.size() != edgeIndexes.size() || indexes.stream().anyMatch(i -> i == null || i < 0 || i >= draft.edges().size())) {
            throw new BusinessException(400, "勾选的知识点或关系不在预览中，或编号重复");
        }
        record Link(String parent, String child) {}
        var links = new HashSet<Link>();
        var edges = new ArrayList<AiKnowledgeGraphDraft.Edge>();
        for (int i = 0; i < draft.edges().size(); i++) {
            if (!indexes.contains(i)) continue;
            var edge = draft.edges().get(i);
            if (!codes.contains(edge.sourceCode()) || !codes.contains(edge.targetCode())) {
                throw new BusinessException(422, "请同时勾选每条关系的两个知识点");
            }
            if ("CONTAINS".equals(edge.relationType())) links.add(new Link(edge.sourceCode(), edge.targetCode()));
            edges.add(edge);
        }
        for (var node : nodes) {
            if (node.parentCode() != null && !links.contains(new Link(node.parentCode(), node.code()))) {
                throw new BusinessException(422, "请保留上级知识点和父子包含关系：" + node.name());
            }
        }
        return new AiKnowledgeGraphDraft(nodes, List.copyOf(edges));
    }
}
