package com.smartcourse.backend.teaching.grounding;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.GroundingRequests.Query;
import com.smartcourse.backend.teaching.extraction.PythonOperation;
import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Passage;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.service.AiChatService;
import com.smartcourse.backend.teaching.insight.ClassEvidenceSource;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EvidenceSearch {
    @Schema(name = "EvidenceSearchSource")
    public record Source(String key, long resourceId, String title, int revision, long nodeId, String topic,
                         String quote, String location, Integer second, String role, String reason,
                         boolean lexicalMatch, PythonOperation operation, long version, int fragmentNumber) {}
    @Schema(name = "EvidenceSearchReport")
    public record Report(List<Source> matches, boolean partial, List<String> uncovered, boolean modelReady,
                         String suggestedKey, String selectionNote) {}

    private static final int MAX_PARENTS = 200;
    private static final ObjectMapper JSON = new ObjectMapper();
    private final TeacherCourseAccess access;
    private final EntityManager em;
    private final GraphRevisions revisions;
    private final AiChatService model;

    public EvidenceSearch(TeacherCourseAccess access, EntityManager em, GraphRevisions revisions, AiChatService model) {
        this.access = access;
        this.em = em;
        this.revisions = revisions;
        this.model = model;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Report find(String auth, Long courseId, Long classId, Query query) {
        var sources = ClassEvidenceSource.open(access, em, auth, courseId, classId);
        Long teacher = sources.teacherId();
        query.validate();
        revisions.check(courseId, query.graphVersion());
        var selected = new LinkedHashSet<>(query.knowledgeNodeIds());
        var names = new HashMap<Long,String>();
        em.createQuery("""
                select n.id, n.nodeName from KnowledgeNode n
                where n.courseId = :course and n.id in :ids and n.deleted = false and n.status = 'CONFIRMED'
                """, Tuple.class).setParameter("course", courseId).setParameter("ids", selected)
                .getResultList().forEach(row -> names.put(row.get(0, Long.class), row.get(1, String.class)));
        if (names.size() != selected.size()) throw new BusinessException(422, "请仅选择本课已确认的知识点");

        // Follow incoming dependencies only. Similar topics and unreviewed hits cannot become citations.
        var parents = em.createQuery("""
                select distinct n.id, n.nodeName from KnowledgeEdge e, KnowledgeNode n
                where e.sourceNodeId = n.id and e.targetNodeId in :targets
                  and e.relationType in ('PREREQUISITE', 'PRECEDES') and e.deleted = false
                  and n.courseId = :course and n.deleted = false and n.status = 'CONFIRMED'
                  and n.id not in :targets order by n.id
                """, Tuple.class).setParameter("targets", selected).setParameter("course", courseId)
                .setMaxResults(MAX_PARENTS + 1).getResultList();
        parents.stream().limit(MAX_PARENTS).forEach(row -> names.put(row.get(0, Long.class), row.get(1, String.class)));

        var pool = new ArrayList<Passage>();
        boolean partial = sources.scan(names.keySet(), source -> {
            var hit = source.hit();
            pool.add(new Passage(source.resourceId(), source.revision(), source.edit(), source.title(),
                    hit.nodeId(), names.get(hit.nodeId()), hit.quote(), hit.location(), hit.second(),
                    selected.contains(hit.nodeId()), hit.number(), hit.context()));
        });
        var candidates = EvidenceSelection.inspect(EvidenceRanker.rank(pool, query.goal()));
        var matches = candidates.stream().map(candidate -> {
            var item = candidate.ranked();
            var p = item.passage();
            // A change to scope, graph, goal, edition or approved quote invalidates the reviewed selection.
            String key = fingerprint(teacher, courseId, classId, query, p);
            return new Source(key, p.resourceId(), p.title(), p.revision(), p.nodeId(), p.topic(),
                    p.quote(), p.location(), p.second(), p.direct() ? "DIRECT" : "PREREQUISITE",
                    item.reason(), item.lexicalMatch(), candidate.example().operation(), p.edit(), p.fragmentNumber());
        }).toList();
        var uncovered = new LinkedHashSet<>(selected);
        pool.forEach(p -> uncovered.remove(p.nodeId()));
        boolean incomplete = partial || parents.size() > MAX_PARENTS;
        var choice = EvidenceSelection.choose(candidates, query.goal(), incomplete, pool);
        String key = choice.index() < 0 ? null : matches.get(choice.index()).key();
        return new Report(matches, incomplete, uncovered.stream().map(names::get).toList(),
                model.teachingModelConfigured(), key, choice.note());
    }

    private static String fingerprint(Object... scope) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(scope));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException | JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
