package com.smartcourse.backend.teaching.schedule;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.schedule.ScheduleService.Lesson;
import com.smartcourse.backend.teaching.service.CourseMetadata;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess.Course;
import java.util.*;

/** Earliest scheduled explanation of each confirmed node in this class, not a mastery claim. */
final class SchedulePrerequisites {
    private SchedulePrerequisites() {}
    private static final ObjectMapper JSON = new ObjectMapper();
    record Check(int checked, int unlinked, List<String> cautions) {}

    static Check check(Course course, List<KnowledgeNode> nodes, List<KnowledgeEdge> edges,
                       List<Lesson> oldRows, List<Lesson> newRows, Set<Long> changedChapters) {
        var names = new HashMap<Long, String>();
        var chapters = new HashMap<Long, Set<Long>>();
        for (var node : nodes) {
            if (!"CONFIRMED".equals(node.getStatus())) continue;
            names.put(node.getId(), node.getNodeName());
        }
        // A link can be recorded on the chapter or on the node. Never count a stale ID twice.
        var metadata = JSON.valueToTree(CourseMetadata.read(course.anchor()));
        for (var chapter : metadata.path("catalogNodes")) {
            long id = chapter.path("id").asLong(-1);
            if (id <= 0) continue;
            var points = chapters.computeIfAbsent(id, ignored -> new HashSet<>());
            for (var point : chapter.path("knowledgeNodeIds")) {
                long nodeId = point.asLong(-1);
                if (names.containsKey(nodeId)) points.add(nodeId);
            }
        }
        for (var node : nodes) {
            var points = chapters.get(node.getCatalogNodeId());
            if (points != null && names.containsKey(node.getId())) points.add(node.getId());
        }
        var oldFirst = earliest(oldRows, chapters);
        var newFirst = earliest(newRows, chapters);
        int checked = 0;
        var cautions = new LinkedHashSet<String>();
        for (var edge : edges) {
            if (!"PREREQUISITE".equals(edge.getRelationType()) && !"PRECEDES".equals(edge.getRelationType())) continue;
            Long source = edge.getSourceNodeId(), target = edge.getTargetNodeId();
            if (!names.containsKey(source) || !names.containsKey(target)) continue;
            Lesson first = newFirst.get(source), next = newFirst.get(target);
            if (next == null || (Objects.equals(oldFirst.get(source), first)
                    && Objects.equals(oldFirst.get(target), next))) continue;
            checked++;
            if (first != null && ScheduleService.ORDER.compare(first, next) <= 0) continue;
            String problem = first == null
                    ? "本班日程中未找到先修「" + names.get(source) + "」"
                    : "先修「" + names.get(source) + "」排在 " + first.date() + " " + first.time();
            cautions.add(next.date() + " " + next.time() + " 讲「" + names.get(target) + "」，" + problem + "。");
        }
        int unlinked = (int) changedChapters.stream()
                .filter(c -> chapters.getOrDefault(c, Set.of()).isEmpty()).count();
        return new Check(checked, unlinked, List.copyOf(cautions));
    }

    private static Map<Long, Lesson> earliest(List<Lesson> rows, Map<Long, Set<Long>> chapters) {
        var result = new HashMap<Long, Lesson>();
        for (var row : rows) {
            for (Long node : chapters.getOrDefault(row.chapterId(), Set.of())) {
                result.merge(node, row, (a, b) -> ScheduleService.ORDER.compare(a, b) <= 0 ? a : b);
            }
        }
        return result;
    }
}
