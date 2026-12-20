package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.service.FoundationDataService;
import com.smartcourse.backend.teaching.service.KnowledgeLinkService;
import com.smartcourse.backend.teaching.service.RosterAccess;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.repository.CourseVideoRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.PageResult;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import com.smartcourse.backend.teaching.service.StudentMembershipService;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.repository.UserRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ClassControllerTest {

    @Test
    void listClassesReturnsTeacherOwnedSummariesWithStudentCount() {
        TeachingClassRepository teachingClassRepository = mock(TeachingClassRepository.class);
        ClassStudentRepository classStudentRepository = mock(ClassStudentRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        RosterAccess access = mock(RosterAccess.class);
        ClassController controller = new ClassController(
                teachingClassRepository,
                classStudentRepository,
                userRepository,
                mock(FoundationDataService.class), access, mock(StudentMembershipService.class),
                mock(KnowledgeLinkService.class), mock(CourseResourceRepository.class),
                mock(CourseVideoRepository.class), mock(KnowledgeNodeRepository.class)
        );

        TeachingClass classOne = new TeachingClass();
        classOne.setId(10L);
        classOne.setTeacherId(2L);
        classOne.setClassName("软件2301班");
        classOne.setSemester("2026 春季");
        classOne.setCourseInfoJson("{\"courseName\":\"Python 程序设计\",\"department\":\"软件学院\"}");
        classOne.setStartDate(LocalDate.of(2026, 3, 1));
        classOne.setEndDate(LocalDate.of(2026, 7, 1));
        classOne.setStatus("OPEN");
        classOne.setInviteCode("ABC123");
        classOne.setCreatedAt(LocalDateTime.of(2026, 3, 1, 9, 0));

        var count = mock(ClassStudentRepository.Size.class);
        when(count.getGroupId()).thenReturn(10L);
        when(count.getAmount()).thenReturn(2L);
        when(access.visibleClasses("Bearer user-2")).thenReturn(List.of(classOne));
        when(classStudentRepository.studentCounts(List.of(10L))).thenReturn(List.of(count));

        ApiResponse<PageResult<Map<String, Object>>> response = controller.listClasses(
                "Bearer user-2",
                1,
                10
        );

        PageResult<Map<String, Object>> page = response.getData();
        assertThat(page.getTotal()).isEqualTo(1);
        assertThat(page.getRecords()).hasSize(1);
        assertThat(page.getRecords().get(0))
                .containsEntry("id", 10L)
                .containsEntry("courseId", 10L)
                .containsEntry("teacherId", 2L)
                .containsEntry("className", "软件2301班")
                .containsEntry("semester", "2026 春季")
                .containsEntry("studentCount", 2)
                .containsEntry("inviteCode", "ABC123");
        assertThat(page.getRecords().get(0).get("courseInfo"))
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("courseName", "Python 程序设计")
                .containsEntry("department", "软件学院");
    }
}
