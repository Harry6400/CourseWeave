package com.smartcourse.backend.teaching.studio;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.KnowledgeReferenceRequest;
import com.smartcourse.backend.teaching.dto.StudioRequests.EvidenceQuery;
import com.smartcourse.backend.teaching.reference.ReferenceService;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Read-only projection. Never serialize observations, person identifiers or free-form evidence. */
@Service
public class LearningEvidence {
    public record Dimension(String name, int shown, int practice, int unknown) {}
    public record FollowUp(int people, int notScheduled, int pending, int absent, int blank,
                           int unverified, int passed, int needsPractice) {}
    public record Report(String schema, Long courseId, Long classId, Long revision, String task,
                         Long graphVersion, Long knowledgeNodeId, String topic, int observations,
                         List<Dimension> dimensions, FollowUp all, FollowUp withAiHelp) {}
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> NAMES = List.of("原理解释","功能完整性","边界测试","可靠性判断","独立迁移");
    private static final Set<String> ASSISTED = Set.of("AI 解释报错","AI 给出思路","AI 提供代码");
    private final StudioService studio;
    private final ReferenceService references;
    private final KnowledgeNodeRepository nodes;

    public LearningEvidence(StudioService studio, ReferenceService references, KnowledgeNodeRepository nodes) {
        this.studio = studio;
        this.references = references;
        this.nodes = nodes;
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Report summarize(String auth, Long course, Long group, EvidenceQuery q) {
        var state = studio.load(auth, course, group);
        if (!state.revision().equals(q.revision())) throw new BusinessException(409,"备课记录已更新，请重新载入");
        if (q.task()==null || q.task().isBlank() || q.knowledgeNodeId()==null)
            throw new BusinessException(400,"请选择作业和知识点");
        JsonNode book = JSON.valueToTree(state.content());
        // Legacy observations carry only title and topic. Reject ambiguous links instead of guessing an ID.
        var designs = new ArrayList<JsonNode>();
        designs.add(book.path("draft"));
        book.path("designs").forEach(designs::add);
        designs.removeIf(row -> !q.task().equals(row.path("title").asText()));
        if (designs.size()!=1) throw new BusinessException(409,"需要唯一同名的已保存任务设计");
        var design = designs.get(0);
        List<Long> selected = new ArrayList<>();
        design.path("knowledgeNodeIds").forEach(id -> selected.add(id.asLong()));
        if (!selected.contains(q.knowledgeNodeId())) throw new BusinessException(422,"该知识点不属于所选设计");
        long version = design.path("graphVersion").asLong(-1);
        var selection = references.validate(auth,new KnowledgeReferenceRequest(course,group,version,selected));
        String topic = selection.nodes().stream().filter(n -> n.id().equals(q.knowledgeNodeId()))
                .findFirst().orElseThrow().nodeName();
        if (nodes.countByCourseIdAndNodeNameAndStatusAndDeletedFalse(course,topic,"CONFIRMED")!=1)
            throw new BusinessException(409,"知识点重名，请先核对本课图谱和观察记录");
        return project(course,group,q,version,topic,book);
    }

    static Report project(Long course, Long group, EvidenceQuery q, long version, String topic, JsonNode book) {
        var latest = new LinkedHashMap<String,JsonNode>();
        int observations = 0;
        for (var row : book.path("observations")) {
            if (!q.task().equals(row.path("task").asText()) || !topic.equals(row.path("topic").asText())) continue;
            String alias = row.path("alias").asText().strip();
            if (alias.isEmpty() || row.path("facts").asText().isBlank()) continue;
            observations++;
            // Records are prepended. A correction edits its original position.
            latest.putIfAbsent(alias,row);
        }
        if (latest.isEmpty()) throw new BusinessException(422,"本作业与知识点还没有已保存的学习证据");
        var followUps = new HashMap<String,JsonNode>();
        for (var item : book.path("practice").path("retests"))
            followUps.put(item.path("source").asText(),item);
        var counts = new ArrayList<Dimension>();
        for (int i=0; i<NAMES.size(); i++) {
            int shown=0, practice=0;
            for (var row : latest.values()) {
                String level = row.path("levels").path(i).asText();
                if ("已展示".equals(level)) shown++;
                if ("需练习".equals(level)) practice++;
            }
            counts.add(new Dimension(NAMES.get(i),shown,practice,latest.size()-shown-practice));
        }
        var assisted = latest.values().stream().filter(r -> ASSISTED.contains(r.path("help").asText())).toList();
        return new Report("courseweave.teaching.evidence.v1",course,group,q.revision(),q.task(),version,
                q.knowledgeNodeId(),topic,observations,counts,follow(latest.values(),followUps),follow(assisted,followUps));
    }

    /** Shared by the per-task report and class graph. Pass only the latest observation per task/topic/alias. */
    public static FollowUp follow(Collection<JsonNode> rows, Map<String, JsonNode> followUps) {
        int missing=0, pending=0, absent=0, blank=0, uncertain=0, passed=0, practice=0;
        for (var row : rows) {
            var item = followUps.get(row.path("id").asText());
            if (item==null) { missing++; continue; }
            switch (item.path("outcome").asText()) {
                case "待复测" -> pending++;
                case "缺席" -> absent++;
                case "未作答" -> blank++;
                case "独立通过", "独立需练习" -> {
                    if (item.path("evidence").asText().isBlank() || item.path("variant").asText().isBlank()) uncertain++;
                    else if ("独立通过".equals(item.path("outcome").asText())) passed++;
                    else practice++;
                }
                default -> uncertain++;
            }
        }
        return new FollowUp(rows.size(),missing,pending,absent,blank,uncertain,passed,practice);
    }
}
