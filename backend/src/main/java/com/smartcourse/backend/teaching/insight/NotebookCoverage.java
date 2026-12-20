package com.smartcourse.backend.teaching.insight;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.teaching.studio.LearningEvidence;
import com.smartcourse.backend.teaching.studio.LearningEvidence.FollowUp;
import java.util.*;

/** Resolve legacy title/topic observations to current node IDs once, before grouping retests. */
record NotebookCoverage(Map<Long, Integer> designs, Map<Long, FollowUp> outcomes, boolean partial) {
    private static final ObjectMapper JSON = new ObjectMapper();
    private record Owner(String task, String alias) {}

    static NotebookCoverage empty(boolean partial) {
        return new NotebookCoverage(Map.of(), Map.of(), partial);
    }

    static NotebookCoverage project(String content, long version, Map<Long, String> nodes) {
        if (content == null || content.length() > 400_000) return empty(true);
        JsonNode book;
        try {
            book = JSON.readTree(content);
        } catch (JsonProcessingException ex) {
            return empty(true);
        }
        if (!book.isObject() || invalidArray(book.path("designs"), 200)
                || invalidArray(book.path("observations"), 2000)
                || invalidArray(book.path("practice").path("retests"), 2000)) return empty(true);

        var byName = new HashMap<String, Long>();
        nodes.forEach((id, name) -> byName.merge(name, id, (a, b) -> -1L));
        var tasks = new HashMap<String, Set<Long>>();
        var designs = new HashMap<Long, Integer>();
        var drafts = new ArrayList<JsonNode>();
        if (book.has("draft")) drafts.add(book.get("draft"));
        book.path("designs").forEach(drafts::add);
        boolean partial = false;
        for (var design : drafts) {
            String title = design.path("title").asText("");
            var ids = design.path("knowledgeNodeIds");
            var valid = new HashSet<Long>();
            if (!ids.isArray() || ids.size() > 100) {
                partial = true;
            } else if (!ids.isEmpty()) {
                var graph = design.path("graphVersion");
                boolean current = graph.isIntegralNumber() && graph.canConvertToLong() && graph.asLong() == version;
                for (var id : ids) {
                    if (!id.isIntegralNumber() || !id.canConvertToLong() || !nodes.containsKey(id.asLong())) {
                        current = false;
                        break;
                    }
                    valid.add(id.asLong());
                }
                // A stale design cannot supply evidence under a new graph, even if the title still matches.
                if (!current) {
                    valid.clear();
                    partial = true;
                }
                valid.forEach(id -> designs.merge(id, 1, Integer::sum));
            }
            // Duplicate titles are not usable as an observation key, including an older archived copy.
            if (!title.isBlank()) tasks.merge(title, valid, (a, b) -> Set.of());
        }

        var latest = new HashMap<Long, Map<Owner, JsonNode>>();
        for (var row : book.path("observations")) {
            String task = row.path("task").asText("");
            String alias = row.path("alias").asText("").strip();
            Long id = byName.get(row.path("topic").asText(""));
            if (id == null || id <= 0 || !tasks.getOrDefault(task, Set.of()).contains(id)
                    || alias.isBlank() || row.path("facts").asText("").isBlank()) {
                partial = true;
                continue;
            }
            // The notebook prepends new records; corrections do not change the insertion order.
            latest.computeIfAbsent(id, key -> new HashMap<>()).putIfAbsent(new Owner(task, alias), row);
        }
        var retests = new HashMap<String, JsonNode>();
        for (var item : book.path("practice").path("retests")) {
            String source = item.path("source").asText("");
            if (source.isBlank() || retests.putIfAbsent(source, item) != null) {
                // Ambiguous or damaged historical links must not count as independently verified.
                retests.put(source, JSON.createObjectNode());
                partial = true;
            }
        }
        var outcomes = new HashMap<Long, FollowUp>();
        latest.forEach((id, records) -> outcomes.put(id, LearningEvidence.follow(records.values(), retests)));
        return new NotebookCoverage(designs, outcomes, partial);
    }

    private static boolean invalidArray(JsonNode node, int max) {
        return !node.isMissingNode() && (!node.isArray() || node.size() > max);
    }
}
