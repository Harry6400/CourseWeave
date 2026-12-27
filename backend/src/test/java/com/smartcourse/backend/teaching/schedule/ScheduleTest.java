package com.smartcourse.backend.teaching.schedule;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.RegisteredTeacherTest;
import com.smartcourse.backend.teaching.dto.ScheduleRequest;
import com.smartcourse.backend.teaching.dto.ScheduleRequest.Change;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeEdgeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.schedule.ScheduleService.Lesson;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:schedule;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "file.upload-dir=target/schedule-test-uploads",
        "ai.provider=disabled", "smart-course.mail.enabled=false"
})
class ScheduleTest extends RegisteredTeacherTest {
    @Autowired ScheduleService schedules;
    @Autowired ScheduleEditor editor;
    @Autowired TeachingClassRepository classes;
    @Autowired GraphCommands graph;
    @Autowired JdbcTemplate jdbc;
    private long course, second, other;
    private String stranger;

    @BeforeEach void init() {
        course = create("Python", "01 班");
        second = create("Python", "02 班");
        other = create("数据结构", "算法班");
        stranger = "Bearer user-" + anotherTeacher();
    }

    private long create(String courseName, String name) {
        var room = new TeachingClass();
        room.setClassName(name);
        room.setTeacherId(teacherId);
        room.setSemester("春季");
        room.setStatus("OPEN");
        room.setStartDate(LocalDate.of(2027, 2, 1));
        room.setEndDate(LocalDate.of(2027, 6, 30));
        room.setCourseInfoJson("""
                {"courseName":"%s","catalogNodes":[{"id":101,"title":"选键"},{"id":102,"title":"左连接"},{"id":103,"title":"实验"}]}
                """.formatted(courseName));
        return classes.saveAndFlush(room).getId();
    }

    private Lesson row(long room, long chapter, int day) {
        return new Lesson("2027-03-%02d".formatted(day), "08:30", room, chapter, "综合楼 A 101");
    }

    private ScheduleRequest request(long courseId, long classId, long version, Change... edits) {
        return new ScheduleRequest(courseId, classId, version, List.of(edits), null);
    }

    private ScheduleRequest previewed(ScheduleRequest request) {
        return new ScheduleRequest(request.courseId(), request.classId(), request.version(),
                request.changes(), editor.preview(teacherAuth, request).fingerprint());
    }

    private void rejects(int code, Runnable work) {
        assertThatThrownBy(work::run).isInstanceOfSatisfying(BusinessException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(code));
    }

    @Test void onlyTeacherCanReadTheirOwnCourseAndNeverViaAnotherClassId() {
        var first = row(course, 101, 5);
        var next = row(second, 102, 1);
        var foreign = row(other, 101, 2);
        editor.apply(teacherAuth, previewed(request(course, course, 0, new Change(null, first))));
        editor.apply(teacherAuth, previewed(request(course, second, 1, new Change(null, next))));
        editor.apply(teacherAuth, previewed(request(other, other, 2, new Change(null, foreign))));
        assertThat(schedules.read(teacherAuth, null).lessons()).containsExactly(next, foreign, first);
        assertThat(schedules.courseLessons(teacherAuth, course)).containsExactly(next, first);
        assertThat(schedules.courseLessons(teacherAuth, other)).containsExactly(foreign);
        assertThat(schedules.read(stranger, null).lessons()).isEmpty();
        rejects(403, () -> schedules.courseLessons(stranger, course));
        rejects(403, () -> schedules.courseLessons(teacherAuth, second));
        rejects(400, () -> schedules.courseLessons(teacherAuth, null));
        rejects(401, () -> schedules.read(null, null));
        rejects(403, () -> editor.preview(stranger, request(course, course, 3, new Change(first, null))));
        rejects(403, () -> editor.preview(teacherAuth, request(course, second, 3, new Change(first, null))));
        rejects(403, () -> editor.preview(teacherAuth, request(course, second, 3, new Change(next, first))));
        rejects(403, () -> editor.preview(teacherAuth, request(course, other, 3, new Change(foreign, null))));
    }

    @Test void moveAsSetKeepsOtherClassAndUnselectedExamAndDoesNotDuplicateOnRetry() {
        Lesson first = row(second, 101, 1), later = row(second, 102, 8), exam = row(second, 103, 22);
        Lesson shifted = row(second, 101, 8), finalLesson = row(second, 102, 15), control = row(course, 101, 2);
        editor.apply(teacherAuth, previewed(request(course, course, 0, new Change(null, control))));
        editor.apply(teacherAuth, previewed(request(course, second, 1,
                new Change(null, first), new Change(null, later), new Change(null, exam))));
        var move = request(course, second, 2, new Change(first, shifted), new Change(later, finalLesson));
        var approval = previewed(move);
        assertThat(schedules.read(teacherAuth, course).lessons()).containsExactly(first, control, later, exam);
        assertThat(editor.apply(teacherAuth, approval).lessons()).containsExactly(control, shifted, finalLesson, exam);
        rejects(409, () -> editor.apply(teacherAuth, approval));
        assertThat(schedules.read(teacherAuth, course).version()).isEqualTo(3);
        assertThat(schedules.courseLessons(teacherAuth, course)).containsExactly(control, shifted, finalLesson, exam);
    }

    @Test void conflictAcrossCoursesOrWithinOneBatchCannotBeConfirmed() {
        Lesson old = row(other, 101, 2), fresh = row(second, 102, 2);
        editor.apply(teacherAuth, previewed(request(other, other, 0, new Change(null, old))));
        var blocked = request(course, second, 1, new Change(null, fresh), new Change(null, row(second, 103, 3)));
        assertThat(editor.preview(teacherAuth, blocked).conflicts()).singleElement().asString().contains("数据结构", "算法班", "08:30");
        rejects(409, () -> editor.apply(teacherAuth, previewed(blocked)));
        var same = request(course, second, 1, new Change(null, row(second, 101, 3)), new Change(null, row(second, 103, 3)));
        rejects(409, () -> editor.apply(teacherAuth, previewed(same)));
        assertThat(schedules.read(teacherAuth, null).lessons()).containsExactly(old);
    }

    @Test void prerequisitesUseConfirmedLinksFromThisClassOnlyAndFlagUnmovedSuccessors() {
        var source = graph.createNode(teacherAuth, new CreateKnowledgeNodeRequest(course, 101L, "连接键",
                "KEY", null, "基础", null, null), 0L);
        var target = graph.createNode(teacherAuth, new CreateKnowledgeNodeRequest(course, null, "左连接",
                "LEFT", null, "基础", null, null), 1L);
        graph.createEdge(teacherAuth,
                new CreateKnowledgeEdgeRequest(source.getId(), target.getId(), "PREREQUISITE", BigDecimal.ONE), 2L);
        var anchor = classes.findById(course).orElseThrow();
        anchor.setCourseInfoJson(anchor.getCourseInfoJson().replace("\"title\":\"左连接\"",
                "\"title\":\"左连接\",\"knowledgeNodeIds\":[" + target.getId() + "]"));
        classes.saveAndFlush(anchor);
        Lesson old = row(second, 101, 3), later = row(second, 102, 10), control = row(course, 101, 1);
        editor.apply(teacherAuth, previewed(request(course, course, 0, new Change(null, control))));
        var missing = editor.preview(teacherAuth, request(course, second, 1, new Change(null, later)));
        assertThat(missing.cautions()).singleElement().asString().contains("未找到先修", "连接键");
        var setup = request(course, second, 1, new Change(null, old), new Change(null, later));
        assertThat(editor.preview(teacherAuth, setup).cautions()).isEmpty();
        editor.apply(teacherAuth, previewed(setup));
        var delay = request(course, second, 2, new Change(old, row(second, 101, 17)));
        var preview = editor.preview(teacherAuth, delay);
        assertThat(preview.prerequisitesChecked()).isEqualTo(1);
        assertThat(preview.unlinkedChapters()).isZero();
        assertThat(preview.cautions()).singleElement().asString().contains("2027-03-10", "左连接", "连接键", "2027-03-17");
        var remove = editor.preview(teacherAuth, request(course, second, 2, new Change(old, null)));
        assertThat(remove.cautions()).singleElement().asString().contains("未找到先修");
        var extra = request(course, second, 2, new Change(null, new Lesson("2027-09-20", "14:30", second, 103L, "")));
        assertThat(editor.preview(teacherAuth, extra).unlinkedChapters()).isEqualTo(1);
        assertThat(editor.preview(teacherAuth, extra).cautions()).singleElement().asString().contains("起止日期");
        assertThat(schedules.read(teacherAuth, course).version()).isEqualTo(2);
    }

    @Test void changedGraphOrCatalogAndModifiedPayloadForceNewReview() {
        var original = request(course, second, 0, new Change(null, row(second, 101, 1)));
        rejects(409, () -> editor.apply(teacherAuth, original));
        var approval = previewed(original);
        var changed = new ScheduleRequest(course, second, 0L, List.of(new Change(null, row(second, 101, 2))), approval.fingerprint());
        rejects(409, () -> editor.apply(teacherAuth, changed));
        graph.createNode(teacherAuth, new CreateKnowledgeNodeRequest(course, 101L, "连接键", "KEY", null, "基础", null, null), 0L);
        rejects(409, () -> editor.apply(teacherAuth, approval));
        var next = previewed(original);
        var anchor = classes.findById(course).orElseThrow();
        anchor.setCourseInfoJson(anchor.getCourseInfoJson().replace("选键", "连接键与粒度"));
        classes.saveAndFlush(anchor);
        rejects(409, () -> editor.apply(teacherAuth, next));
        assertThat(schedules.read(teacherAuth, course).lessons()).isEmpty();
    }

    @Test void rejectsInvalidDatesUnknownChaptersAndArchivedAdditions() {
        for (var invalid : List.of(
                new Lesson("2027-02-29", "15:00", second, 101L, ""),
                new Lesson("2027-03-01", "24:00", second, 101L, ""),
                new Lesson("2027-03-01", "09:00", second, 101L, "室\n号"),
                new Lesson("2027-03-01", "09:00", second, 101L, "教".repeat(41)),
                new Lesson("2027-03-01", "09:00", second, null, ""))) {
            rejects(400, () -> editor.preview(teacherAuth, request(course, second, 0, new Change(null, invalid))));
        }
        rejects(409, () -> editor.preview(teacherAuth, request(course, second, 0, new Change(null, row(second, 999, 1)))));
        var add = request(course, second, 0, new Change(null, row(second, 101, 1)));
        editor.apply(teacherAuth, previewed(add));
        var classroom = classes.findById(second).orElseThrow();
        classroom.setStatus("ARCHIVED");
        classes.saveAndFlush(classroom);
        rejects(409, () -> editor.preview(teacherAuth, request(course, second, 1, new Change(null, row(second, 101, 3)))));
        editor.apply(teacherAuth, previewed(request(course, second, 1, new Change(row(second, 101, 1), null))));
        assertThat(schedules.read(teacherAuth, null).lessons()).isEmpty();
    }

    @Test void fullPreviewListsAllWarningsAndRejectsOversizedBatches() {
        var changes = new ArrayList<Change>();
        for (int index = 0; index < 101; index++) {
            var date = LocalDate.of(2027, 9, 1).plusDays(index);
            changes.add(new Change(null, new Lesson(date.toString(), "10:00", second, 101L, "")));
        }
        var max = new ScheduleRequest(course, second, 0L, changes.subList(0, 100), null);
        var check = editor.preview(teacherAuth, max);
        assertThat(check.cautions()).hasSize(100);
        assertThat(check.cautionCount()).isEqualTo(check.cautions().size());
        var over = new ScheduleRequest(course, second, 0L, changes, null);
        rejects(400, () -> editor.preview(teacherAuth, over));
        assertThat(schedules.read(teacherAuth, null).version()).isZero();
    }

    @Test void malformedStoredRowsCannotBeSilentlyDroppedOnWrite() {
        editor.apply(teacherAuth, previewed(request(course, second, 0, new Change(null, row(second, 101, 1)))));
        var upcoming = previewed(request(course, second, 1, new Change(null, row(second, 102, 8))));
        jdbc.update("update teaching_agenda set lessons_json = ? where teacher_id = ?", "[{}]", teacherId);
        rejects(409, () -> schedules.read(teacherAuth, null));
        rejects(409, () -> editor.apply(teacherAuth, upcoming));
        assertThat(jdbc.queryForObject("select lessons_json from teaching_agenda where teacher_id = ?",
                String.class, teacherId)).isEqualTo("[{}]");
    }

    @Test void concurrentFirstInsertAcrossTwoCoursesHasOneWinner() throws Exception {
        var first = previewed(request(course, course, 0, new Change(null, row(course, 101, 4))));
        var otherCourse = previewed(request(other, other, 0, new Change(null, row(other, 101, 5))));
        var pool = Executors.newFixedThreadPool(2);
        var barrier = new CyclicBarrier(2);
        try {
            var attempts = List.of(first, otherCourse).stream().map(r -> pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    editor.apply(teacherAuth, r);
                    return 200;
                } catch (BusinessException ex) {
                    return ex.getCode();
                }
            })).toList();
            assertThat(List.of(attempts.get(0).get(15, TimeUnit.SECONDS), attempts.get(1).get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(schedules.read(teacherAuth, null).lessons()).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
