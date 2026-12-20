package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.repository.StudentProfileRepository;
import com.smartcourse.backend.repository.FoundationStudentRepository;
import com.smartcourse.backend.teaching.service.RosterAccess;
import com.smartcourse.backend.teaching.service.StudentMembershipService;
import com.smartcourse.backend.teaching.service.KnowledgeLinkService;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.repository.CourseVideoRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.service.FoundationDataService;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RosterAccessTest {
    private static final String AUTH = "Bearer user-8";
    private final UserRepository users = mock(UserRepository.class);
    private final TeachingClassRepository classes = mock(TeachingClassRepository.class);
    private final ClassStudentRepository members = mock(ClassStudentRepository.class);
    private final FoundationDataService library = mock(FoundationDataService.class);
    private final StudentProfileRepository profiles = mock(StudentProfileRepository.class);
    private final RosterAccess access = new RosterAccess(classes, users);
    private final StudentMembershipService membership = new StudentMembershipService(members, users,
            profiles, mock(FoundationStudentRepository.class), library, mock(PasswordEncoder.class));
    private final TeacherStudentController students = new TeacherStudentController(
            classes, members, users, profiles, membership, access, library);
    private final ClassController groups = new ClassController(classes, members, users, library, access,
            membership, mock(KnowledgeLinkService.class), mock(CourseResourceRepository.class),
            mock(CourseVideoRepository.class), mock(KnowledgeNodeRepository.class));

    private void account(String type, String status) {
        User user = new User();
        user.setUserType(type);
        user.setStatus(status);
        when(users.findByIdAndDeletedFalse(8L)).thenReturn(Optional.of(user));
    }

    @Test
    void onlyEnabledTeachersCanBrowseBothLibraries() {
        assertThatThrownBy(() -> students.searchAllStudents(null, "")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> groups.listImportedClasses(null)).isInstanceOf(BusinessException.class);
        account("STUDENT", "ENABLED");
        assertThatThrownBy(() -> groups.listImportedClasses(AUTH)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> students.importStudents(AUTH, null, null)).hasMessageContaining("教师");
        account("TEACHER", "DISABLED");
        assertThatThrownBy(() -> students.searchAllStudents(AUTH, "")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(library);
        account("TEACHER", "ENABLED");
        students.searchAllStudents(AUTH, "");
        groups.listImportedClasses(AUTH);
        verify(library).activeStudents();
        verify(library).activeClasses();
    }

    private TeachingClass group(long id, String name, String status) {
        TeachingClass row = new TeachingClass();
        row.setId(id);
        row.setTeacherId(8L);
        row.setClassName(name);
        row.setCourseInfoJson("{\"courseName\":\"Python编程与数据分析基础\"}");
        row.setStatus(status);
        return row;
    }

    @Test
    void evenAnEnabledOwnerCannotChangeAnArchivedRoster() {
        account("TEACHER", "ENABLED");
        when(classes.lockOwnedClass(3L, 8L)).thenReturn(Optional.of(group(3, "乙", "ARCHIVED")));
        assertThatThrownBy(() -> groups.removeStudent(AUTH, 3L, 9L))
            .isInstanceOf(BusinessException.class).hasMessageContaining("已归档");
        verifyNoInteractions(members);
    }

    @Test
    void onlyUniqueOpenPythonClassesProduceAccountsAndMemberships() throws Exception {
        account("TEACHER", "ENABLED");
        var history = group(5, "历史", "OPEN");
        history.setCourseInfoJson("{\"courseName\":\"其他课程\"}");
        var rooms = List.of(group(1,"甲","OPEN"), group(2,"甲","OPEN"), group(3,"乙","ARCHIVED"),
                group(4,"丙","OPEN"), history);
        var scoped = rooms.stream().map(tc -> {
            var row = mock(TeachingClassRepository.OwnedRoom.class);
            when(row.getClassroom()).thenReturn(tc);
            when(classes.lockOwnedClass(tc.getId(), 8L)).thenReturn(Optional.of(tc));
            return row;
        }).toList();
        when(classes.teacherRoster(8L)).thenReturn(scoped);
        User saved = new User();
        saved.setId(51L);
        when(users.save(any(User.class))).thenReturn(saved);
        String csv = "姓名,学号,班级\n示例,01,甲\n示例,02,乙\n示例,03,历史\n示例,04,\n示例,05,丙";
        var file = new MockMultipartFile("file", csv.getBytes(StandardCharsets.UTF_8));
        var result = students.importStudents(AUTH, null, file).getData();
        assertThat(result).containsEntry("successCount", 1).containsEntry("skippedCount", 4);
        verify(users).save(any(User.class));
        verify(members).save(argThat(row -> row.getClassId().equals(4L) && row.getStudentId().equals(51L)));
    }
}
