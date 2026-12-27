package com.smartcourse.backend.teaching.library;

import io.swagger.v3.oas.annotations.media.Schema;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.LessonLibraryRequests.Capture;
import com.smartcourse.backend.teaching.dto.StudioRequests.Save;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.library.LessonContents.*;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.PythonCourse;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import com.smartcourse.backend.teaching.studio.StudioService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LessonLibrary {
    static final int LIMIT = 240, MAX_CHARS = 4_000_000;

    @Schema(name = "LessonLibrarySummary")
    public record Summary(long id, String title, String type, long graphVersion, List<String> topics,
                          int fileCount, Instant savedAt, int edition) {}
    public record Shelf(List<Summary> items, int limit, int usedChars, int maxChars) {}
    public record SourceUse(String title, int edition, String kind) {}
    public record LessonSourceHistory(List<SourceUse> items, boolean partial) {}
    public record TopicState(long id, String name, String currentName) {}
    public record FileState(long id, String title, int revision, boolean available, boolean changed) {}
    @Schema(name = "LessonLibraryPreview")
    public record Preview(Summary summary, Draft draft, long graphVersion, List<TopicState> topics,
                          List<FileState> files, long revision) {}
    @Schema(name = "LessonLibraryReceipt")
    public record Receipt(Summary summary, long revision, boolean reused) {}
    private record Scope(long teacher, long course, long room) {}

    private final EntityManager em;
    private final TeacherCourseAccess access;
    private final GraphRevisions graph;
    private final KnowledgeNodeRepository nodes;
    private final StudioService studio;

    public LessonLibrary(EntityManager em, TeacherCourseAccess access, GraphRevisions graph,
                         KnowledgeNodeRepository nodes, StudioService studio) {
        this.em = em;
        this.access = access;
        this.graph = graph;
        this.nodes = nodes;
        this.studio = studio;
    }

    private Scope scope(String auth, Long course, Long room, boolean lock) {
        long teacher = access.teacherId(auth);
        var owner = lock ? access.lockCourse(auth, course, room) : access.course(teacher, course);
        if (!PythonCourse.TITLE.equals(owner.name())) throw new BusinessException(400, "教案库仅支持 Python 课程");
        var member = owner.members().stream().filter(row -> row.getId().equals(room)).findFirst()
                .orElseThrow(() -> new BusinessException(403, "教学班不属于本课程"));
        if (!"OPEN".equals(member.getStatus())) throw new BusinessException(409, "教学班已归档，请重新选班");
        return new Scope(teacher, course, room);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Shelf list(String auth, Long course, Long room) {
        return shelf(scope(auth, course, room, false));
    }

    // Only the small metadata projection is needed for search. No notebook or snapshot bodies.
    private Shelf shelf(Scope scope) {
        var rows = em.createQuery("""
                select s.id, s.title, s.taskType, s.graphVersion, s.topics, s.fileCount, s.savedAt, s.edition, s.chars
                  from LessonSnapshot s
                 where s.teacherId = :teacher and s.courseId = :course and s.classId = :room
                 order by s.id desc
                """, Tuple.class).setParameter("teacher", scope.teacher()).setParameter("course", scope.course())
                .setParameter("room", scope.room()).setMaxResults(LIMIT).getResultList();
        var items = new ArrayList<Summary>();
        int chars = 0;
        for (var row : rows) {
            items.add(new Summary(row.get(0, Long.class), row.get(1, String.class), row.get(2, String.class),
                    row.get(3, Long.class), List.of(LessonContents.decode(row.get(4, String.class), String[].class)),
                    row.get(5, Integer.class), row.get(6, Instant.class), row.get(7, Integer.class)));
            chars += row.get(8, Integer.class);
        }
        return new Shelf(items, LIMIT, chars, MAX_CHARS);
    }

    private static Summary summary(LessonSnapshot s) {
        return new Summary(s.id, s.title, s.taskType, s.graphVersion,
                List.of(LessonContents.decode(s.topics, String[].class)), s.fileCount, s.savedAt, s.edition);
    }

    private Map<Long, String> names(Scope scope, Draft draft) {
        var result = new HashMap<Long, String>();
        for (var node : nodes.findByCourseIdAndIdInAndDeletedFalseAndStatusOrderById(
                scope.course(), draft.knowledgeNodeIds(), "CONFIRMED")) {
            result.put(node.getId(), node.getNodeName());
        }
        return result;
    }

    // A class snapshot follows its quoted file. The history editor separately checks the latest write version.
    private record VisibleFile(File snapshot, Long editVersion) {}
    private Map<Long, VisibleFile> visible(Scope scope, List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        var rows = em.createQuery("""
                select f.id, f.resourceTitle, e.revision, coalesce(e.citationVersion, e.lockVersion), e.lockVersion
                  from CourseResource f left join MaterialEdition e on e.id = f.id
                 where f.id in :ids and f.uploaderId = :teacher and f.deleted = false
                   and ((e.id is null and f.classId = :room) or
                        (f.classId = :course and e.courseId = :course and (e.audience = '*' or (e.audience like ',%' and e.audience like :scope)
                        or (e.audience like '*,%' and e.audience not like :scope))))
                """, Tuple.class).setParameter("ids", ids).setParameter("teacher", scope.teacher())
                .setParameter("course", scope.course()).setParameter("room", scope.room())
                .setParameter("scope", "%," + scope.room() + ",%").getResultList();
        var result = new HashMap<Long, VisibleFile>();
        for (var row : rows) {
            var id = row.get(0, Long.class);
            var snapshot = new File(id, row.get(1, String.class),
                    Objects.requireNonNullElse(row.get(2, Integer.class), 1), row.get(3, Long.class));
            result.put(id, new VisibleFile(snapshot, row.get(4, Long.class)));
        }
        return result;
    }

    /** Explicit teacher action only. The shelf caps the scan at 240 documents and 4M characters per room. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public LessonSourceHistory history(String auth, Long course, Long room, Long id, Long version) {
        var scope = scope(auth, course, room, false);
        if (id == null || id < 1 || version == null || version < 0)
            throw new BusinessException(400, "请指定资料编号和编辑版本");
        var file = visible(scope, List.of(id)).get(id);
        if (file == null || !version.equals(file.editVersion()))
            throw new BusinessException(409, "资料版本或班级可见范围已变化，请刷新后重新核对");
        var rows = em.createQuery("""
                select s.title, s.edition, s.document from LessonSnapshot s
                 where s.teacherId = :teacher and s.courseId = :course and s.classId = :room
                 order by s.id desc
                """, Tuple.class).setParameter("teacher", scope.teacher()).setParameter("course", scope.course())
                .setParameter("room", scope.room()).setMaxResults(LIMIT + 1).getResultList();
        var uses = new ArrayList<SourceUse>();
        boolean partial = rows.size() > LIMIT;
        for (var row : rows.subList(0, Math.min(rows.size(), LIMIT))) {
            try {
                var kind = LessonSourceUse.find(row.get(2, String.class), id, file.snapshot().revision());
                if (kind != null) uses.add(new SourceUse(row.get(0, String.class), row.get(1, Integer.class), kind.name()));
            } catch (BusinessException unreadable) {
                partial = true;
            }
        }
        return new LessonSourceHistory(uses, partial);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Preview preview(String auth, Long course, Long room, Long id) {
        var scope = scope(auth, course, room, false);
        var item = em.createQuery("""
                select s from LessonSnapshot s
                 where s.id = :id and s.teacherId = :teacher and s.courseId = :course and s.classId = :room
                """, LessonSnapshot.class).setParameter("id", id).setParameter("teacher", scope.teacher())
                .setParameter("course", course).setParameter("room", room).getResultList().stream().findFirst()
                .orElseThrow(() -> new BusinessException(404, "未找到本班教案版本"));
        var contents = LessonContents.decode(item.document, LessonContents.class);
        var names = names(scope, contents.draft());
        var files = visible(scope, contents.draft().resourceIds());
        var topics = contents.topics().stream().map(topic ->
                new TopicState(topic.id(), topic.name(), names.get(topic.id()))).toList();
        var states = contents.files().stream().map(file -> {
            var current = files.get(file.id());
            return new FileState(file.id(), current == null ? "" : file.title(), file.revision(),
                    current != null, current != null && !current.snapshot().equals(file));
        }).toList();
        long revision = em.createQuery("""
                select b.revision from TeachingNotebook b
                 where b.teacherId = :teacher and b.courseId = :course and b.classId = :room
                """, Long.class).setParameter("teacher", scope.teacher()).setParameter("course", course)
                .setParameter("room", room).getResultList().stream().findFirst().orElse(-1L) + 1;
        return new Preview(summary(item), contents.draft(), graph.current(course), topics, states, revision);
    }

    private LessonContents contents(Scope scope, Draft draft) {
        if (draft.title().isBlank() || draft.title().length() > 120)
            throw new BusinessException(400, "教案标题须为 1 到 120 字");
        graph.check(scope.course(), draft.graphVersion());
        if (draft.knowledgeNodeIds().isEmpty()) throw new BusinessException(400, "请先关联至少一个知识点");
        var names = names(scope, draft);
        if (draft.knowledgeNodeIds().size() != names.size())
            throw new BusinessException(422, "知识点失效或重复，请重新选择本课已确认知识点");
        var files = visible(scope, draft.resourceIds());
        if (draft.resourceIds().size() != files.size())
            throw new BusinessException(409, "有附件重复、换版或本班不可见，请刷新后重新选择");
        return new LessonContents(draft, draft.knowledgeNodeIds().stream().map(id -> new Topic(id, names.get(id))).toList(),
                draft.resourceIds().stream().map(files::get).map(VisibleFile::snapshot).toList());
    }

    /** Existing evidence and usage checks resolve the current lesson by its unique title in this notebook. */
    private static Map<String, Object> nextState(Capture request, String title) {
        Object previous = request.content().get("designs");
        var designs = previous instanceof List<?> list ? new ArrayList<Object>(list) : new ArrayList<>();
        for (var entry : designs) {
            if (entry instanceof Map<?, ?> design && title.strip().equals(design.get("title").toString().strip()))
                throw new BusinessException(409, "本班已有同名课次，请改名或打开原课次继续编辑");
        }
        if ("KEEP".equals(request.mode())) return request.content();
        var next = new LinkedHashMap<>(request.content());
        designs.add(0, next.remove("draft"));
        next.put("designs", designs);
        return next;
    }

    /** A single course lock covers the notebook, graph, visibility and per-room capacity check. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Receipt capture(String auth, Long course, Long room, Capture request) {
        var scope = scope(auth, course, room, true);
        if (request.revision() == null || request.revision() < 0
                || !("KEEP".equals(request.mode()) || "NEXT".equals(request.mode())))
            throw new BusinessException(400, "请核对备课修订号和归档方式");
        studio.validateBackup(auth, course, room, new Save(request.revision(), request.content()));
        var draft = LessonContents.draft(request.content().get("draft"));
        var next = nextState(request, draft.title());
        var document = contents(scope, draft);
        var record = new LessonSnapshot(course, room, scope.teacher(), document);
        var existing = em.createQuery("""
                select s from LessonSnapshot s where s.classId = :room and s.courseId = :course
                 and s.teacherId = :teacher and s.fingerprint = :fingerprint
                """, LessonSnapshot.class).setParameter("course", course).setParameter("teacher", scope.teacher())
                .setParameter("room", room).setParameter("fingerprint", record.fingerprint)
                .getResultList().stream().findFirst();
        var current = studio.load(auth, course, room);
        if (!current.revision().equals(request.revision())) {
            // A retried command may have committed before the response was lost. Never replay an old write.
            // The first JPA save can insert and update in one transaction. Revisions are opaque, not sequential.
            if (existing.isPresent() && request.revision() < current.revision() && next.equals(current.content()))
                return new Receipt(summary(existing.get()), current.revision(), true);
            throw new BusinessException(409, "本班记录已更新，请先备份本地编辑再重新载入");
        }
        if (existing.isEmpty()) {
            var totals = em.createQuery("""
                    select count(s), coalesce(sum(s.chars), 0),
                           coalesce(max(case when s.title = :title then s.edition else 0 end), 0)
                      from LessonSnapshot s where s.classId = :room and s.courseId = :course
                       and s.teacherId = :teacher
                    """, Tuple.class).setParameter("title", record.title).setParameter("course", course)
                    .setParameter("teacher", scope.teacher()).setParameter("room", room).getSingleResult();
            if (totals.get(0, Long.class) >= LIMIT || totals.get(1, Long.class) + record.chars > MAX_CHARS)
                throw new BusinessException(409, "本班教案库已达上限，可继续保存本班记录或导出备份，原稿已保留");
            record.edition = 1 + totals.get(2, Integer.class);
            em.persist(record);
        }
        var saved = studio.saveCapture(auth, course, room, new Save(request.revision(), next));
        return new Receipt(summary(existing.orElse(record)), saved.revision(), existing.isPresent());
    }
}
