package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import java.math.BigDecimal;
import java.util.*;

/** Pure topology checks. PRECEDES is the legacy name for PREREQUISITE. */
public final class GraphRules {
    private GraphRules() {}

    private static String kind(String relation) {
        return "PRECEDES".equals(relation) ? "PREREQUISITE" : relation;
    }

    public static void checkEdge(List<KnowledgeEdge> edges, KnowledgeEdge candidate) {
        checkEdge(edges, candidate, List.of());
    }

    public static boolean exists(List<KnowledgeEdge> edges, KnowledgeEdge candidate) {
        return edges.stream().anyMatch(e -> Batch.Key.from(e).equals(Batch.Key.from(candidate)));
    }

    public static void checkEdge(List<KnowledgeEdge> edges, KnowledgeEdge candidate, List<KnowledgeNode> nodes) {
        new Batch(edges, nodes, candidate.getId()).append(candidate);
    }

    /** One mutable index per transaction/preview. Never cached across courses or graph revisions. */
    public static final class Batch {
        private record Key(Long source, Long target, String relation) {
            static Key from(KnowledgeEdge edge) {
                Long source = edge.getSourceNodeId(), target = edge.getTargetNodeId();
                if ("RELATED".equals(edge.getRelationType()) && source != null && target != null && source > target)
                    return new Key(target, source, "RELATED");
                return new Key(source, target, kind(edge.getRelationType()));
            }
        }

        private final Set<Key> stored = new HashSet<>();
        private final Map<Long, Set<Long>> prerequisites = new HashMap<>();
        private final Map<Long, Set<Long>> children = new HashMap<>();

        public Batch(List<KnowledgeEdge> edges, List<KnowledgeNode> nodes) {
            this(edges, nodes, null);
        }

        private Batch(List<KnowledgeEdge> edges, List<KnowledgeNode> nodes, Long except) {
            for (var edge : edges) {
                if (except != null && except.equals(edge.getId())) continue;
                index(Key.from(edge));
            }
            // Older node hierarchies can include a pointer without a physical CONTAINS edge.
            for (var node : nodes) {
                if (node.getParentId() != null)
                    children.computeIfAbsent(node.getParentId(), k -> new HashSet<>()).add(node.getId());
            }
        }

        public boolean exists(KnowledgeEdge edge) {
            return stored.contains(Key.from(edge));
        }

        private void index(Key key) {
            stored.add(key);
            var successors = successors(key.relation());
            if (successors != null) successors.computeIfAbsent(key.source(), k -> new HashSet<>()).add(key.target());
        }

        private Map<Long, Set<Long>> successors(String relation) {
            if ("PREREQUISITE".equals(relation)) return prerequisites;
            if ("CONTAINS".equals(relation)) return children;
            return null;
        }

        /** A rejected edge leaves the index unchanged, including for optional suggestions. */
        public void append(KnowledgeEdge candidate) {
            var key = Key.from(candidate);
            if (key.relation() == null || !Set.of("CONTAINS", "PREREQUISITE", "RELATED", "APPLIES_TO", "EXPLAINS").contains(key.relation()))
                throw new BusinessException(400, "知识关系类型无效");
            var weight = candidate.getWeight();
            if (weight == null || weight.compareTo(new BigDecimal("0.01")) < 0 || weight.compareTo(new BigDecimal("999.99")) > 0
                    || weight.stripTrailingZeros().scale() > 2)
                throw new BusinessException(400, "关系权重应在 0.01 到 999.99 之间，最多两位小数");
            if (key.source() == null || key.target() == null || key.source().equals(key.target()))
                throw new BusinessException(400, "不能将知识点关联到自身，请选择两个不同知识点");
            if (stored.contains(key)) throw new BusinessException(409, "该知识关系已存在");

            var next = successors(key.relation());
            if (next != null && reaches(next, key.target(), key.source()))
                throw new BusinessException(422, "先修或包含关系不能形成循环");
            index(key);
        }

        private static boolean reaches(Map<Long, Set<Long>> next, Long from, Long goal) {
            if (!next.containsKey(from)) return false;
            var queue = new ArrayDeque<Long>();
            var seen = new HashSet<Long>();
            queue.add(from);
            seen.add(from);
            while (!queue.isEmpty()) {
                for (var target : next.getOrDefault(queue.remove(), Set.of())) {
                    if (target.equals(goal)) return true;
                    if (seen.add(target)) queue.add(target);
                }
            }
            return false;
        }
    }
}
