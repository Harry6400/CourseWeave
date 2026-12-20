package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import java.util.*;

/** Same checks for model-local codes and persisted IDs. Containment never implies a prerequisite. */
final class GraphRules<K> {
    static final String CONTAINS = "CONTAINS";
    static final String PREREQUISITE = "PREREQUISITE";
    static final String RELATED = "RELATED";

    private record Link<K>(K source, K target, String type) {}

    private final Set<Link<K>> links = new HashSet<>();
    private final Map<K, K> parents = new HashMap<>();
    private final Map<K, List<K>> successors = new HashMap<>();

    static String type(String type) {
        if ("PRECEDES".equals(type)) return PREREQUISITE;
        if (!CONTAINS.equals(type) && !PREREQUISITE.equals(type) && !RELATED.equals(type)
                && !"EXPLAINS".equals(type) && !"APPLIES_TO".equals(type)) {
            throw new BusinessException(422, "不支持的知识关系类型");
        }
        return type;
    }

    // Ignore preexisting duplicates when checking a new edit. An old graph must still be editable.
    void existing(K from, K to, String type) {
        if ("PRECEDES".equals(type)) type = PREREQUISITE;
        if (!links.add(new Link<>(from, to, type))) return;
        switch (type) {
            case CONTAINS -> parents.putIfAbsent(to, from);
            case PREREQUISITE -> successors.computeIfAbsent(from, ignored -> new ArrayList<>()).add(to);
            case RELATED -> links.add(new Link<>(to, from, type));
        }
    }

    void add(K from, K to, String type) {
        type = type(type);
        if (from.equals(to)) throw new BusinessException(422, "不能将知识点关联到自身");
        if (links.contains(new Link<>(from, to, type))) throw new BusinessException(409, "该关系已存在");
        if (CONTAINS.equals(type) && parents.containsKey(to)) {
            throw new BusinessException(409, "该知识点已有父级，请先解除原包含关系");
        }
        if (PREREQUISITE.equals(type) && reachable(to, from)) {
            throw new BusinessException(422, "前置知识形成循环，请检查先修方向");
        }
        existing(from, to, type);
        if (CONTAINS.equals(type)) level(to);
    }

    private boolean reachable(K start, K end) {
        Set<K> seen = new HashSet<>();
        var queue = new ArrayDeque<K>();
        queue.add(start);
        while (!queue.isEmpty()) {
            K current = queue.remove();
            if (end.equals(current)) return true;
            if (seen.add(current)) queue.addAll(successors.getOrDefault(current, List.of()));
        }
        return false;
    }

    K parent(K key) { return parents.get(key); }

    int level(K key) {
        Set<K> path = new HashSet<>();
        while (key != null) {
            if (!path.add(key)) throw new BusinessException(422, "包含关系形成循环，不能把知识点放到自己的下级");
            key = parent(key);
        }
        return path.size();
    }
}
