package com.smartcourse.backend.teaching.studio;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.ProbeCitation;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.material.EditionService;
import com.smartcourse.backend.teaching.service.ProbeMarkers;
import org.springframework.stereotype.Service;

import java.util.*;

/** Called after the notebook/lesson writer has locked the course. Never resolve an old id to its successor. */
@Service
class NotebookSources {
    private static final ObjectMapper JSON = new ObjectMapper()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    private final EditionService editions;
    private final GraphRevisions graph;

    NotebookSources(EditionService editions, GraphRevisions graph) {
        this.editions = editions;
        this.graph = graph;
    }

    private record Sources(long graphVersion, String probes, List<Long> resourceIds, List<ProbeCitation> citations) {}

    void changed(String auth, Long course, Long room, Map<String,Object> prior, Map<String,Object> next,
                 boolean capture) {
        // A classroom-only save must not rewrite or block on an unchanged historical design.
        var changes = new ArrayList<Sources>();
        var draft = next.get("draft");
        if (draft != null && (capture || !draft.equals(prior.get("draft"))))
            changes.add(JSON.convertValue(draft, Sources.class));
        if (next.get("designs") instanceof List<?> designs && !designs.isEmpty()) {
            var previous = prior.get("designs") instanceof List<?> old ? new HashSet<>(old) : Set.of();
            for (var design : designs) {
                if (!previous.contains(design)) changes.add(JSON.convertValue(design, Sources.class));
            }
        }
        if (changes.isEmpty()) return;
        var ids = new LinkedHashSet<Long>();
        changes.forEach(d -> ids.addAll(d.resourceIds()));
        try {
            verify(auth, course, room, changes, ids);
        } catch (BusinessException e) {
            // Already authorized for this classroom. A no-longer-visible selection conflicts with the draft.
            if (e.getCode() != 403) throw e;
            throw new BusinessException(409, e.getMessage());
        }
    }

    List<EditionService.Attachment> handoff(String auth, Long course, Long room, Object draft, List<Long> selected) {
        var designs = draft == null ? List.<Sources>of() : List.of(JSON.convertValue(draft, Sources.class));
        var ids = new LinkedHashSet<>(selected);
        var files = verify(auth, course, room, designs, new LinkedHashSet<>(ids));
        // A teacher-only quotation is not an instruction to attach the document.
        return ids.stream().map(files::get).toList();
    }

    private Map<Long,EditionService.Attachment> verify(String auth, Long course, Long room,
                                                       List<Sources> designs, Set<Long> ids) {
        var nodes = new LinkedHashSet<Long>();
        var versions = new HashSet<Long>();
        for (var design : designs) {
            if (design.citations() == null || design.citations().isEmpty()) continue;
            versions.add(design.graphVersion());
            for (var note : design.citations()) {
                nodes.add(note.nodeId());
                ids.add(note.resourceId());
            }
        }
        if (ids.isEmpty()) return Map.of();
        versions.forEach(v -> graph.check(course, v));
        var selected = new ArrayList<>(nodes);
        for (int from = 0; from < selected.size(); from += 100)
            editions.requireNodes(course, selected.subList(from, Math.min(from + 100, selected.size())));
        var files = new HashMap<Long,EditionService.Attachment>();
        for (var file : editions.attachments(auth, course, room, ids)) files.put(file.id(), file);
        for (var design : designs) check(design, files);
        return files;
    }

    private static void check(Sources sources, Map<Long,EditionService.Attachment> files) {
        if (sources.citations() == null || sources.citations().isEmpty()) return;
        for (var note : sources.citations()) {
            var file = files.get(note.resourceId());
            String where = "资料 #" + note.resourceId() + " 第 " + note.revision() + " 版第 " + note.fragmentNumber() + " 段";
            if (file == null || !Objects.equals(file.version(), note.version()) || file.revision() != note.revision()
                    || file.evidence().stream().noneMatch(hit -> Objects.equals(hit.nodeId(), note.nodeId())
                        && hit.number() == note.fragmentNumber() && note.quote().equals(hit.quote())))
                throw new BusinessException(409, where + " 已变动，请重新检索或将该出处转为教师笔记。");
            if (!ProbeMarkers.contains(sources.probes(), note))
                throw new BusinessException(409, where + " 与追问中的引文不一致，请核对原文或转为教师笔记。");
        }
    }
}
