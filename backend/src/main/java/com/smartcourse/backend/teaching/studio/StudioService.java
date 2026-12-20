package com.smartcourse.backend.teaching.studio;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.KnowledgeReferenceRequest;
import com.smartcourse.backend.teaching.dto.StudioRequests.*;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.reference.ReferenceService;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudioService {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final TeacherCourseAccess access;
    private final EntityManager em;
    private final ReferenceService references;
    private final GraphRevisions graph;
    private final NotebookSources notebookSources;

    public StudioService(TeacherCourseAccess access, EntityManager em, ReferenceService references,
                         GraphRevisions graph, NotebookSources notebookSources) {
        this.access = access;
        this.em = em;
        this.references = references;
        this.graph = graph;
        this.notebookSources = notebookSources;
    }
    public record Notebook(Long revision, Map<String,Object> content, String mode, String preference, Instant expiresAt) {}
    public record Handoff(String schema, Long courseId, Long classId, Long referenceId, Design design,
                          List<ReferenceService.Evidence> knowledge, List<Source> resources, Map<String,Object> plan) {}
    public record Source(Long resourceId, String title, String fileName, int revision,
                         String purpose, List<com.smartcourse.backend.teaching.service.MaterialEvidence.Hit> evidence) {}

    private enum Access { READ, PROMPT, WRITE }
    private TeachingNotebook find(String auth, Long courseId, Long classId, Access mode) {
        var teacher = access.teacherId(auth);
        var course = mode == Access.WRITE ? access.lockCourse(auth, courseId, classId) : access.course(teacher, courseId);
        var target = course.members().stream().filter(c -> c.getId().equals(classId)).findFirst()
                .orElseThrow(() -> new BusinessException(403, "教学班不属于该课程"));
        if (mode != Access.READ && !"OPEN".equals(target.getStatus())) throw new BusinessException(409, "教学班已归档");
        var book = em.find(TeachingNotebook.class, classId);
        if (book == null) {
            book = new TeachingNotebook();
            book.classId = classId;
            book.courseId = courseId;
            book.teacherId = teacher;
            book.content = "{}";

        }
        if (!book.courseId.equals(courseId) || !book.teacherId.equals(teacher)) throw new BusinessException(403,"备课记录归属不符");
        return book;
    }

    private TeachingNotebook edit(String auth, Long courseId, Long classId, Long revision) {
        var book = find(auth, courseId, classId, Access.WRITE);
        if (!Objects.equals(revisionOf(book), revision)) {
            throw new BusinessException(409, "另一个窗口已修改此班记录，请备份后刷新");
        }
        if (book.revision == null) em.persist(book);
        return book;
    }

    private static long revisionOf(TeachingNotebook book) {
        return book.revision == null ? 0L : book.revision + 1;
    }

    private static boolean activePreference(TeachingNotebook book) {
        return book.preference != null && (book.expiresAt == null || book.expiresAt.isAfter(Instant.now()));
    }

    @SuppressWarnings("unchecked")
    private Notebook view(TeachingNotebook book) {
        boolean active = activePreference(book);
        try {
            return new Notebook(revisionOf(book), JSON.readValue(book.content, Map.class),
                    !active ? "OFF" : book.expiresAt == null ? "LONG" : "SHORT",
                    active ? book.preference : "", active ? book.expiresAt : null);
        } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    @Transactional(readOnly=true)
    public Notebook load(String auth, Long courseId, Long classId) {
        return view(find(auth,courseId,classId,Access.READ));
    }

    /** Validate the teacher's reviewed scope in a short snapshot on each side of the model call.
     * Never fall back to a newer preference and never serialize classroom observations. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public String promptContext(String auth, Long courseId, Long classId, Prompt request) {
        var book = find(auth, courseId, classId, Access.PROMPT);
        if (request.topic() == null || request.goal() == null || request.topic().isBlank() || request.goal().isBlank()
                || request.topic().length() + request.goal().length() > 2000)
            throw new BusinessException(400, "请指定知识点和简短的教学目标");
        if (request.graphVersion() != null) graph.check(courseId, request.graphVersion());
        if ((request.includeMemory() || request.revision() != null)
                && !Objects.equals(request.revision(), revisionOf(book)))
            throw new BusinessException(409, "请刷新本班记录并重新确认拟稿内容");
        if (request.includeMemory() && !activePreference(book))
            throw new BusinessException(409, "本班教学偏好已过期或清除，请重新核对");
        return "知识点 " + request.topic() + "\n目标 " + request.goal()
                + (request.includeMemory() ? "\n教学偏好 " + book.preference : "");
    }

    @Transactional(readOnly=true)
    public void validateBackup(String auth, Long courseId, Long classId, Save backup) {
        find(auth,courseId,classId,Access.READ);
        NotebookSchema.encode(backup.content());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Notebook saveCapture(String auth, Long courseId, Long classId, Save request) {
        return write(auth, courseId, classId, request, true);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Notebook save(String auth, Long courseId, Long classId, Save request) {
        return write(auth, courseId, classId, request, false);
    }

    private Notebook write(String auth, Long courseId, Long classId, Save request, boolean capture) {
        var book = edit(auth, courseId, classId, request.revision());
        String encoded = NotebookSchema.encode(request.content());
        notebookSources.changed(auth, courseId, classId, view(book).content(), request.content(), capture);
        book.content = encoded;
        em.flush();
        return view(book);
    }

    @Transactional
    public Notebook remember(String auth, Long courseId, Long classId, Memory request) {
        var book = edit(auth, courseId, classId, request.revision());
        if ("OFF".equals(request.mode())) {
            book.preference = null;
            book.expiresAt = null;
        } else {
            if (!("LONG".equals(request.mode()) || "SHORT".equals(request.mode())) || request.preference() == null
                    || request.preference().isBlank() || request.preference().length() > 200)
                throw new BusinessException(400, "只保存 1 到 200 字教学偏好");
            book.preference = request.preference().strip();
            book.expiresAt = "SHORT".equals(request.mode()) ? Instant.now().plusSeconds(3600) : null;
        }
        em.flush();
        return view(book);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Handoff handoff(String auth, Long courseId, Long classId, Design d) {
        var book = find(auth, courseId, classId, Access.WRITE);
        var saved=view(book);
        if (!Objects.equals(saved.revision(), d.revision())) throw new BusinessException(409, "请先保存最新设计");
        if (d.type() == null || !Set.of("HOMEWORK","READING","EXAM","CHECKIN","VIDEO").contains(d.type())
                || java.util.stream.Stream.of(d.title(),d.goal(),d.statement(),d.aiPolicy(),d.startAt(),d.dueAt(),d.probes())
                    .anyMatch(s -> s == null || s.isBlank() || s.length()>16000)) throw new BusinessException(400, "请补全教学设计、验证问题及起止时间");
        try {
            if (!LocalDateTime.parse(d.startAt()).isBefore(LocalDateTime.parse(d.dueAt())))
                throw new BusinessException(400, "结束时间须晚于开始时间");
        } catch (java.time.format.DateTimeParseException ex) { throw new BusinessException(400, "请填写有效时间"); }
        var ids = d.resourceIds() == null ? List.<Long>of() : d.resourceIds();
        if (ids.size() > 50 || ids.stream().anyMatch(Objects::isNull)) throw new BusinessException(400,"资料编号无效");
        var attachments = notebookSources.handoff(auth, courseId, classId, saved.content().get("draft"), ids);
        var sources = attachments.stream().map(a ->
                new Source(a.id(),a.title(),a.fileName(),a.revision(),a.purpose(),a.evidence())).toList();
        if ("VIDEO".equals(d.type()) && attachments.stream().noneMatch(a -> "VIDEO".equals(a.type()))
                || "READING".equals(d.type()) && ids.isEmpty()) throw new BusinessException(400,"请添加对应的阅读材料或视频");
        if(d.knowledgeNodeIds()==null || d.knowledgeNodeIds().isEmpty()) throw new BusinessException(400,"请关联知识点");
        var receipt = references.confirm(auth, new KnowledgeReferenceRequest(courseId,classId,d.graphVersion(),d.knowledgeNodeIds()));
        var topics = receipt.selection().nodes().stream().map(ReferenceService.Evidence::nodeName).toList();
        var plan = NotebookSchema.handoffPlan(saved.content(),d,topics);
        return new Handoff("courseweave.teaching.design.v1", courseId, classId, receipt.id(), d, receipt.selection().nodes(), sources, plan);
    }
}
