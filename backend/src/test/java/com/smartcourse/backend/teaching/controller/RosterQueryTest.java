package com.smartcourse.backend.teaching.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.FoundationStudent;
import com.smartcourse.backend.entity.StudentProfile;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.teaching.service.PythonCourse;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:roster_queries;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/roster-uploads", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
})
@Transactional
class RosterQueryTest {
    @Autowired EntityManager em;
    @Autowired TeacherStudentController roster;
    @Autowired ClassController classes;

    private <T> T measured(int queryCount, Supplier<T> read) {
        em.flush();
        em.clear();
        var stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        T result = read.get();
        em.flush();
        assertThat(stats.getPrepareStatementCount()).isEqualTo(queryCount);
        assertThat(stats.getEntityInsertCount() + stats.getEntityUpdateCount() + stats.getEntityDeleteCount()).isZero();
        return result;
    }

    @Test
    void pagesDistinctAccountsAcrossClassesBeforeReadingDetails() {
        User teacher = account("roster-teacher", "TEACHER");
        String auth = token(teacher);
        var one = room(teacher, "软件一班");
        var two = room(teacher, "一班");
        two.setStatus("ARCHIVED");
        User shared = account("shared", "STUDENT");
        join(one, shared.getId());
        join(one, shared.getId());
        join(two, shared.getId());
        join(one, teacher.getId());
        join(one, 999999999L);
        User removed = account("deleted", "STUDENT");
        removed.setDeleted(true);
        join(one, removed.getId());
        join(one, account("former", "STUDENT").getId()).setDeleted(true);
        var first = measured(4, () -> roster.listStudents(auth, 1, 1, "", null, "").getData());
        assertThat(first.getTotal()).isOne();
        assertThat(first.getRecords().get(0)).containsEntry("classId", one.getId())
                .containsEntry("className", "软件一班、一班").containsEntry("id", shared.getId());

        for (int i = 0; i < 120; i++) {
            var user = account("student-" + i, "STUDENT");
            join(one, user.getId());
            join(two, user.getId());
        }
        var page = measured(4, () -> roster.listStudents(auth, 2, 100, "", null, "").getData());
        assertThat(page.getTotal()).isEqualTo(121);
        assertThat(page.getRecords()).hasSize(21).allSatisfy(row -> assertThat(row)
                .containsEntry("className", "软件一班、一班").doesNotContainEntry("id", shared.getId()));
        var beyond = measured(2, () -> roster.listStudents(auth, Integer.MAX_VALUE, Integer.MAX_VALUE, "", null, "").getData());
        assertThat(beyond.getRecords()).isEmpty();
        assertThat(beyond.getPageSize()).isEqualTo(1000);

        var list = measured(3, () -> classes.listClasses(auth, -2, 0).getData());
        assertThat(list.getRecords()).hasSize(1);
        assertThat(list.getRecords().get(0)).containsEntry("studentCount", 121);
        assertThat(measured(3, () -> classes.getClassDetail(auth, one.getId()).getData())).containsEntry("studentCount", 121);
        var members = measured(3, () -> classes.listStudents(auth, one.getId(), 1, 2).getData());
        assertThat(members.getTotal()).isEqualTo(121);
        assertThat(members.getRecords()).hasSize(2).extracting(ClassStudent::getStudentId)
                .contains(shared.getId()).doesNotHaveDuplicates();
        assertThat(measured(2, () -> classes.listStudents(auth, one.getId(), Integer.MAX_VALUE, 1000)
                .getData().getRecords())).isEmpty();
        assertThat(measured(1, () -> classes.getStudentClasses(token(shared)).getData())).hasSize(2)
                .allSatisfy(row -> assertThat(row).containsEntry("teacherName", teacher.getRealName()));
    }

    @Test
    void matchesVisibleProfileAndClassBeforeMergingAndExporting() {
        User teacher = account("filter-owner", "TEACHER");
        String auth = token(teacher);
        var a = room(teacher, "基础班");
        var b = room(teacher, "实验班");
        var other = room(account("external", "TEACHER"), "外部班");
        var legacy = room(teacher, "旧课程");
        legacy.setCourseInfoJson("{\"courseName\":\"其他课程\"}");
        var imported = room(teacher, "行政班");
        imported.setClassType("IMPORTED");

        var student = account("s1", "STUDENT");
        for (var room : java.util.List.of(a, b, other, legacy, imported)) {
            join(room, student.getId());
        }
        var profile = new StudentProfile();
        profile.setUserId(student.getId());
        profile.setStudentNo(" F-1 ");
        profile.setSchool("院校");
        profile.setMajor("旧专业");
        em.persist(profile);
        var foundation = new FoundationStudent();
        foundation.setStudentNo("F-1");
        foundation.setSchool("学校");
        foundation.setMajor("计算机");
        foundation.setRealName("合成资料");
        em.persist(foundation);

        var result = measured(2, () -> roster.listStudents(auth, 1, 5, "实验班", null, " 计算机 ").getData());
        assertThat(result.getRecords()).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("name", "合成资料").containsEntry("foundationStudentId", foundation.getId())
                .containsEntry("school", "学校").containsEntry("className", "实验班").containsEntry("classId", b.getId()));
        var bytes = measured(2, () -> roster.exportStudents(auth, "F-1", null, "").getBody());
        String csv = new String(bytes, StandardCharsets.UTF_8);
        assertThat(csv).containsOnlyOnce("合成资料").contains("基础班、实验班")
                .doesNotContain("旧课程", "行政班", "外部班");
        var all = measured(4, () -> roster.listStudents(auth, 1, 5, "", null, "", true).getData());
        assertThat(all.getRecords()).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("classIds", java.util.List.of(a.getId(), b.getId(), legacy.getId())));
        var export = measured(2, () -> roster.exportStudents(auth, "F-1", null, "", true).getBody());
        assertThat(new String(export, StandardCharsets.UTF_8)).contains("旧课程").doesNotContain("行政班", "外部班");
        assertThat(measured(1, () -> roster.listStudents(auth, 1, 1, "", other.getId(), "").getData().getTotal())).isZero();
        assertThatThrownBy(() -> classes.listStudents(auth, other.getId(), 1, 2))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.getCode()).isEqualTo(404));
    }

    private String token(User user) {
        return "Bearer user-" + user.getId();
    }

    private User account(String name, String type) {
        User user = new User();
        user.setUsername(name);
        user.setRealName(name + "-name");
        user.setPasswordHash("test");
        user.setUserType(type);
        user.setStatus("ENABLED");
        em.persist(user);
        return user;
    }

    private TeachingClass room(User owner, String name) {
        var room = new TeachingClass();
        room.setTeacherId(owner.getId());
        room.setClassName(name);
        room.setCourseInfoJson("{\"courseName\":\"" + PythonCourse.TITLE + "\"}");
        room.setSemester("2026");
        room.setStatus("OPEN");
        em.persist(room);
        return room;
    }

    private ClassStudent join(TeachingClass room, Long studentId) {
        var relation = new ClassStudent();
        relation.setClassId(room.getId());
        relation.setStudentId(studentId);
        relation.setJoinedAt(LocalDateTime.of(2026, 9, 1, 9, 30));
        relation.setStatus("ACTIVE");
        em.persist(relation);
        return relation;
    }
}
