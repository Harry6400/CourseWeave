package com.smartcourse.backend.teaching.schedule;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.dto.ScheduleRequest;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.schedule.ScheduleService.Lesson;
import com.smartcourse.backend.teaching.schedule.ScheduleService.Snapshot;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess.Course;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.EntityManager;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ScheduleEditor {
    @Schema(name = "TeachingSchedulePreview")
    public record Preview(long version, long graphVersion, String fingerprint, List<String> conflicts,
                          List<String> cautions, int cautionCount, int prerequisitesChecked, int unlinkedChapters) {}

    private record Result(Preview preview, List<Lesson> rows, Set<Long> visibleIds) {}
    private static final ObjectMapper JSON = new ObjectMapper();

    private final TeacherCourseAccess access;
    private final TeachingClassRepository classes;
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;
    private final GraphRevisions revisions;
    private final EntityManager em;

    public ScheduleEditor(TeacherCourseAccess access, TeachingClassRepository classes, KnowledgeNodeRepository nodes,
                          KnowledgeEdgeRepository edges, GraphRevisions revisions, EntityManager em) {
        this.access = access;
        this.classes = classes;
        this.nodes = nodes;
        this.edges = edges;
        this.revisions = revisions;
        this.em = em;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Preview preview(String auth, ScheduleRequest request) {
        var teacherId = access.teacherId(auth);
        validate(request);
        var course = access.course(teacherId, request.courseId());
        return plan(teacherId, course, agenda(teacherId), request).preview();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Snapshot apply(String auth, ScheduleRequest request) {
        var teacherId = access.teacherId(auth);
        validate(request);
        // Serialize all of this teacher's courses, including two concurrent first inserts.
        classes.lockCourseOwner(teacherId).orElseThrow(() -> new BusinessException(403, "教师账号不可用"));
        var course = access.lockCourse(auth, request.courseId(), request.classId());
        var agenda = agenda(teacherId);
        var result = plan(teacherId, course, agenda, request);
        if (!result.preview().conflicts().isEmpty())
            throw new BusinessException(409, "与其他课次冲突，请先调整时间");
        if (!result.preview().fingerprint().equals(request.fingerprint()))
            throw new BusinessException(409, "日程、目录、图谱或选择已变化，请重新预览");
        agenda.replace(result.rows());
        if (!em.contains(agenda)) em.persist(agenda);
        return new Snapshot(agenda.version(), ScheduleService.visible(result.rows(), result.visibleIds()));
    }

    private TeacherAgenda agenda(Long teacherId) {
        var row = em.find(TeacherAgenda.class, teacherId);
        return row == null ? new TeacherAgenda(teacherId) : row;
    }

    private static void validate(ScheduleRequest request) {
        if (request == null || request.courseId() == null || request.classId() == null
                || request.version() == null || request.version() < 0)
            throw new BusinessException(400, "请指定课程、教学班和日程版本");
        if (request.changes() == null || request.changes().isEmpty() || request.changes().size() > 100)
            throw new BusinessException(400, "每次请选择 1 到 100 节课");
    }

    private Result plan(Long teacherId, Course course, TeacherAgenda agenda, ScheduleRequest request) {
        var target = course.members().stream().filter(c -> c.getId().equals(request.classId())).findFirst()
                .orElseThrow(() -> new BusinessException(403, "请选择本课程的教学班"));
        if (agenda.version() != request.version())
            throw new BusinessException(409, "其他窗口已修改日程，请重新加载后再试");
        var rooms = new HashMap<Long, String>();
        for (var c : access.courses(teacherId)) {
            String subject = c.id().equals(course.id()) ? "" : c.name() + " · ";
            for (var room : c.members()) rooms.put(room.getId(), subject + room.getClassName());
        }

        var oldRows = agenda.lessons();
        var next = new ArrayList<>(oldRows);
        var additions = new ArrayList<Lesson>();
        var dates = new LinkedHashSet<String>();
        var changedChapters = new HashSet<Long>();
        for (var change : request.changes()) {
            if (change == null || Objects.equals(change.before(), change.after()))
                throw new BusinessException(400, "请选择需要改动的课次");
            if (change.before() != null) {
                requireClass(change.before(), target);
                if (!next.remove(change.before()))
                    throw new BusinessException(409, "原课次已变化，请重新加载日程");
                changedChapters.add(change.before().chapterId());
            }
            if (change.after() != null) {
                Lesson row = change.after();
                requireClass(row, target);
                if (!"OPEN".equals(target.getStatus()))
                    throw new BusinessException(409, "教学班已归档，不能增加或调整课次");
                LocalDate date = row.validatedDate();
                course.requireChapter(row.chapterId());
                if ((target.getStartDate() != null && date.isBefore(target.getStartDate()))
                        || (target.getEndDate() != null && date.isAfter(target.getEndDate())))
                    dates.add(row.date() + " 不在本班起止日期内。");
                additions.add(row);
                changedChapters.add(row.chapterId());
            }
        }
        // Remove all selected originals before adding anything, so moving several weeks
        // together (or swapping two periods) doesn't falsely collide with their former slots.
        Map<String, Lesson> taken = new HashMap<>();
        for (var row : next) if (rooms.containsKey(row.classId())) taken.put(start(row), row);
        var conflicts = new LinkedHashSet<String>();
        for (var row : additions) {
            var occupied = taken.putIfAbsent(start(row), row);
            if (occupied != null)
                conflicts.add(start(row) + " 已安排「" + rooms.get(occupied.classId()) + "」，请换时间或调整选择。");
            next.add(row);
        }
        if (next.size() > 5000 && next.size() > oldRows.size())
            throw new BusinessException(400, "日程已达 5000 节，请先整理原课次");
        next.sort(ScheduleService.ORDER);
        if (next.equals(oldRows)) throw new BusinessException(400, "日程没有变化");
        var graphVersion = revisions.current(course.id());
        var check = SchedulePrerequisites.check(course, nodes.findByCourseIdAndDeletedFalse(course.id()),
                edges.inCourse(course.id()), inClass(oldRows, target), inClass(next, target), changedChapters);
        var cautions = new ArrayList<>(dates);
        cautions.addAll(check.cautions());
        String fingerprint = fingerprint(teacherId, request.version(), request.courseId(), request.classId(),
                request.changes(), graphVersion, course.anchor().getCourseInfoJson(), target.getClassName(),
                target.getStatus(), String.valueOf(target.getStartDate()), String.valueOf(target.getEndDate()), cautions);
        var preview = new Preview(agenda.version(), graphVersion, fingerprint, List.copyOf(conflicts),
                List.copyOf(cautions), cautions.size(), check.checked(), check.unlinked());
        return new Result(preview, next, rooms.keySet());
    }

    private static List<Lesson> inClass(List<Lesson> rows, TeachingClass target) {
        return rows.stream().filter(row -> target.getId().equals(row.classId())).toList();
    }

    private static String start(Lesson row) { return row.date() + " " + row.time(); }

    private static void requireClass(Lesson lesson, TeachingClass target) {
        if (!target.getId().equals(lesson.classId()))
            throw new BusinessException(403, "一次只能调整选中班级的课次");
    }

    private static String fingerprint(Object... scope) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(scope));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException | JsonProcessingException ex) {
            throw new IllegalStateException("无法生成调课预览", ex);
        }
    }
}
