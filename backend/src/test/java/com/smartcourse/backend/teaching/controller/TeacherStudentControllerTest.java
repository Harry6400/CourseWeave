package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.service.FoundationDataService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.PageResult;
import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.StudentProfile;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import com.smartcourse.backend.repository.StudentProfileRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import com.smartcourse.backend.teaching.roster.RosterRow;
import org.springframework.data.domain.PageRequest;
import org.junit.jupiter.api.Test;
import com.smartcourse.backend.teaching.service.StudentMembershipService;
import com.smartcourse.backend.teaching.service.RosterAccess;

class TeacherStudentControllerTest {

    @Test
    void listStudentsReturnsStudentProfilesForTeacherClasses() {
        TeachingClassRepository teachingClassRepository = mock(TeachingClassRepository.class);
        ClassStudentRepository classStudentRepository = mock(ClassStudentRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        StudentProfileRepository studentProfileRepository = mock(StudentProfileRepository.class);
        RosterAccess access = mock(RosterAccess.class);
        TeacherStudentController controller = new TeacherStudentController(
                teachingClassRepository,
                classStudentRepository,
                userRepository,
                studentProfileRepository,
                mock(StudentMembershipService.class), access,
                mock(FoundationDataService.class)
        );

        TeachingClass classOne = new TeachingClass();
        classOne.setId(10L);
        classOne.setTeacherId(2L);
        classOne.setClassName("软件2301班");
        classOne.setCourseInfoJson("{\"courseName\":\"Python编程与数据分析基础\"}");
        TeachingClass legacy = new TeachingClass();
        legacy.setId(12L);
        legacy.setTeacherId(2L);
        legacy.setCourseInfoJson("{\"courseName\":\"其他课程\"}");

        ClassStudent relation = new ClassStudent();
        relation.setClassId(10L);
        relation.setStudentId(1L);
        relation.setJoinedAt(LocalDateTime.of(2026, 6, 1, 9, 30));
        relation.setStatus("ACTIVE");

        User student = new User();
        student.setId(1L);
        student.setUsername("DEMO-002");
        student.setRealName("示例学生");
        student.setUserType("STUDENT");
        student.setEmail("demo2@example.com");
        student.setStatus("ENABLED");
        student.setLastLoginAt(LocalDateTime.of(2026, 6, 24, 10, 30));

        StudentProfile profile = new StudentProfile();
        profile.setUserId(1L);
        profile.setStudentNo("DEMO-002");
        profile.setSchool("东北大学");
        profile.setDepartment("软件学院");
        profile.setGrade("2023级");
        profile.setMajor("软件工程");

        when(access.visibleClasses("Bearer user-2")).thenReturn(List.of(legacy, classOne));
        when(classStudentRepository.distinctStudents(List.of(10L))).thenReturn(1L);
        when(classStudentRepository.studentIds(List.of(10L), PageRequest.of(0, 10))).thenReturn(List.of(1L));
        var row = new RosterRow(relation, student.getUsername(), student.getRealName(), student.getEmail(),
                student.getStatus(), student.getLastLoginAt(), profile, null);
        when(classStudentRepository.rosterPage(List.of(10L), List.of(1L))).thenReturn(List.of(row));

        ApiResponse<PageResult<Map<String, Object>>> response = controller.listStudents(
                "Bearer user-2",
                1,
                10,
                "",
                null,
                ""
        );

        org.mockito.Mockito.verifyNoInteractions(userRepository, studentProfileRepository);
        PageResult<Map<String, Object>> page = response.getData();
        assertThat(page.getTotal()).isEqualTo(1);
        assertThat(page.getRecords()).hasSize(1);
        assertThat(page.getRecords().get(0))
                .containsEntry("id", 1L)
                .containsEntry("accountStatus", "ENABLED")
                .containsEntry("classIds", List.of(10L))
                .containsEntry("name", "示例学生")
                .containsEntry("studentNo", "DEMO-002")
                .containsEntry("email", "demo2@example.com")
                .containsEntry("school", "东北大学")
                .containsEntry("college", "软件学院")
                .containsEntry("major", "软件工程")
                .containsEntry("className", "软件2301班")
                .containsEntry("lastLogin", "2026-06-24 10:30");
    }
}
