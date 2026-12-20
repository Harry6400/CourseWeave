package com.smartcourse.backend.teaching.knowledge;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.dto.PythonAdditions.*;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import static com.smartcourse.backend.teaching.dto.PythonAdditions.Status.*;

/** Immutable, server-derived changes. Existing entities never become write targets. */
record PythonAdditionPlan(Preview preview, Map<String, Long> existingIds, List<Addition> additions, List<Relation> links) {
    private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");
    private static final ObjectMapper JSON = new ObjectMapper();

    record Addition(Item item, int level) {
        KnowledgeNode entity(long courseId, Map<String, Long> ids) {
            var node = new KnowledgeNode();
            node.setCourseId(courseId);
            node.setNodeCode(item.code());
            node.setNodeName(item.name());
            node.setDifficulty(item.difficulty());
            node.setDescription(item.description());
            node.setLevel(level);
            if (item.parentCode() != null) node.setParentId(Objects.requireNonNull(ids.get(item.parentCode())));
            node.setStatus("CONFIRMED");
            node.setSourceType("TEMPLATE");
            return node;
        }
    }

    record Relation(Link link, BigDecimal weight) {
        KnowledgeEdge entity(Map<String, Long> ids) {
            var edge = new KnowledgeEdge();
            edge.setSourceNodeId(Objects.requireNonNull(ids.get(link.sourceCode())));
            edge.setTargetNodeId(Objects.requireNonNull(ids.get(link.targetCode())));
            edge.setRelationType(link.relationType());
            edge.setWeight(weight);
            edge.setSourceType("TEMPLATE");
            return edge;
        }
    }

    private static String key(String value) {
        if (value == null) return "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC);
        return WHITESPACE.matcher(normalized).replaceAll(" ").strip().toLowerCase(Locale.ROOT);
    }

    private static final class Existing {
        private final Map<String, List<KnowledgeNode>> names = new HashMap<>();
        private final Map<String, List<KnowledgeNode>> codes = new HashMap<>();
        private final Map<Long, KnowledgeNode> ids = new HashMap<>();

        Existing(List<KnowledgeNode> nodes) {
            for (var node : nodes) {
                ids.put(node.getId(), node);
                names.computeIfAbsent(key(node.getNodeName()), k -> new ArrayList<>()).add(node);
                codes.computeIfAbsent(key(node.getNodeCode()), k -> new ArrayList<>()).add(node);
            }
        }

        Item classify(KnowledgeNode original, String parentCode) {
            var byName = names.getOrDefault(key(original.getNodeName()), List.of());
            var byCode = codes.getOrDefault(key(original.getNodeCode()), List.of());
            String reason = "";
            Long id = null;
            if (byName.size() > 1) reason = "图谱有多个同名知识点，请先区分名称";
            else if (byCode.size() > 1) reason = "图谱有多个相同编码，请先核对编码";
            else if (!byCode.isEmpty() && !byName.isEmpty() && byCode.get(0) != byName.get(0))
                reason = "名称与编码分别对应不同的已有知识点";
            else if (!byName.isEmpty() && byCode.isEmpty()) reason = "同名知识点的编码不同或为空";
            else if (!byCode.isEmpty() && byName.isEmpty()) reason = "相同编码已用于其他名称";
            else if (!byCode.isEmpty()) {
                var known = byCode.get(0);
                if (!"CONFIRMED".equals(known.getStatus())) reason = "已有同名同码知识点尚未确认";
                else if (!validHierarchy(known)) reason = "已有知识点的上级缺失、成环或层级异常";
                else id = known.getId();
            }
            Status status = !reason.isEmpty() ? CONFLICT : id == null ? MISSING : EXISTING;
            return new Item(original.getNodeCode(), original.getNodeName(), original.getDescription(),
                    original.getDifficulty(), parentCode, status, reason, id);
        }

        private boolean validHierarchy(KnowledgeNode point) {
            // Strictly decreasing nonnegative levels also rule out parent pointer cycles.
            while (point.getParentId() != null) {
                var parent = ids.get(point.getParentId());
                if (parent == null || parent.getLevel() == null || point.getLevel() == null
                        || point.getLevel() <= parent.getLevel()) return false;
                point = parent;
            }
            return point.getLevel() != null && point.getLevel() >= 0;
        }
    }

    static PythonAdditionPlan build(long courseId, long version, List<String> codes, List<KnowledgeNode> template,
                                    List<KnowledgeEdge> relations, List<KnowledgeNode> current, List<KnowledgeEdge> edges) {
        if (codes == null || codes.size() > template.size())
            throw new BusinessException(400, "请提交有效的模板编码列表");
        var selected = new TreeSet<String>();
        for (String code : codes) {
            if (code == null || code.isBlank() || code.length() > 64 || !selected.add(code))
                throw new BusinessException(400, "选择中有空白、重复或无效的知识点编码");
        }

        var sources = new HashMap<Long, String>();
        var uniqueCodes = new HashSet<String>();
        var uniqueNames = new HashSet<String>();
        for (var row : template) {
            if (row.getId() == null || row.getId() >= 0 || row.getLevel() == null || row.getLevel() < 0
                    || key(row.getNodeCode()).isBlank() || key(row.getNodeName()).isBlank()
                    || sources.put(row.getId(), row.getNodeCode()) != null
                    || !uniqueCodes.add(key(row.getNodeCode())) || !uniqueNames.add(key(row.getNodeName())))
                throw invalidTemplate();
        }
        var existing = new Existing(current);
        var items = new LinkedHashMap<String, Item>();
        var levels = new LinkedHashMap<String, Integer>();
        var ids = new HashMap<String, Long>();
        var reused = new HashMap<String, Long>();
        for (var row : template.stream().sorted(Comparator.comparing(KnowledgeNode::getLevel)).toList()) {
            String code = row.getNodeCode();
            String parentCode = sources.get(row.getParentId());
            if (row.getParentId() != null && !items.containsKey(parentCode)) throw invalidTemplate();
            var item = existing.classify(row, parentCode);
            int level = row.getLevel();
            if (item.status() == EXISTING) {
                reused.put(code, item.existingId());
                level = existing.ids.get(item.existingId()).getLevel();
            } else if (item.status() == MISSING && parentCode != null) {
                var parent = items.get(parentCode);
                int depth = levels.get(parentCode);
                if (parent.status() == CONFLICT || depth == Integer.MAX_VALUE) {
                    item = new Item(code, item.name(), item.description(), item.difficulty(), parentCode, CONFLICT,
                            "上级「" + parent.name() + "」存在冲突或层级过深，请先核对", null);
                } else level = Math.max(level, depth + 1);
            }
            items.put(code, item);
            levels.put(code, level);
            ids.put(code, item.existingId() == null ? row.getId() : item.existingId());
        }

        var needed = new HashSet<String>();
        for (String code : selected) {
            var item = items.get(code);
            if (item == null) throw new BusinessException(400, "所选编码不属于全课模板，请重新选择");
            if (item.status() == CONFLICT)
                throw new BusinessException(409, "无法补入「" + item.name() + "」。" + item.reason());
            if (item.status() == EXISTING)
                throw new BusinessException(409, "「" + item.name() + "」已经存在，请刷新后重新选择");
            while (item != null && item.status() == MISSING && needed.add(item.code()))
                item = items.get(item.parentCode());
        }
        var additions = items.values().stream().filter(item -> needed.contains(item.code()))
                .map(item -> new Addition(item, levels.get(item.code()))).toList();
        var addedCodes = additions.stream().map(a -> a.item().code()).toList();
        var required = addedCodes.stream().filter(code -> !selected.contains(code)).toList();

        var full = new ArrayList<Relation>();
        var verified = new ArrayList<Relation>();
        var blocked = new ArrayList<Blocked>();
        var attached = new HashSet<String>();
        var graph = new GraphRules.Batch(edges, current);
        for (var edge : relations) {
            String source = sources.get(edge.getSourceNodeId());
            String target = sources.get(edge.getTargetNodeId());
            String kind = edge.getRelationType();
            if (source == null || target == null || kind == null) throw invalidTemplate();
            var relation = new Relation(new Link(source, target, kind), edge.getWeight());
            full.add(relation);
            // Never backfill a link between two old points, including their original hierarchy.
            if (!needed.contains(source) && !needed.contains(target)) continue;
            if (!needed.contains(source) && !reused.containsKey(source)
                    || !needed.contains(target) && !reused.containsKey(target)) continue;
            if ("CONTAINS".equals(kind)) {
                if (!source.equals(items.get(target).parentCode())) throw invalidTemplate();
                if (!needed.contains(target)) {
                    blocked.add(new Blocked(source, target, kind, "保留已有知识点的原上级，不追加包含关系"));
                    continue;
                }
                attached.add(target);
            }
            var candidate = relation.entity(ids);
            if (graph.exists(candidate)) continue;
            try {
                graph.append(candidate);
                verified.add(relation);
            } catch (BusinessException ex) {
                if (ex.getCode() != 422 || !Set.of("PREREQUISITE", "PRECEDES").contains(kind)) throw ex;
                blocked.add(new Blocked(source, target, kind, "会与已有先修路径形成循环，已跳过"));
            }
        }
        for (var addition : additions)
            if (addition.item().parentCode() != null && !attached.contains(addition.item().code())) throw invalidTemplate();

        var ordered = List.copyOf(items.values());
        var fingerprint = fingerprint(List.of("python-additions-v1", courseId, version, ordered, levels, full,
                selected, addedCodes, required, verified, blocked));
        var preview = new Preview(courseId, version, fingerprint, ordered, addedCodes, required,
                verified.stream().map(Relation::link).toList(), List.copyOf(blocked));
        return new PythonAdditionPlan(preview, Map.copyOf(reused), additions, List.copyOf(verified));
    }

    private static BusinessException invalidTemplate() {
        return new BusinessException(409, "全课模板的编码或父级关系异常，已停止增补");
    }

    /** A deterministic change detector, never a substitute for course authorization or the graph lock. */
    private static String fingerprint(List<?> plan) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(plan)));
        } catch (JsonProcessingException | NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("无法核对模板内容", impossible);
        }
    }
}
