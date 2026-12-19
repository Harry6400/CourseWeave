package com.smartcourse.backend.teaching;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.controller.AuthController;
import com.smartcourse.backend.dto.ApiRequests.LoginRequest;
import com.smartcourse.backend.dto.ApiRequests.RegisterRequest;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.entity.FoundationStudent;
import com.smartcourse.backend.repository.FoundationStudentRepository;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.service.VerificationCodeService;
import com.smartcourse.backend.teaching.controller.ClassController;
import com.smartcourse.backend.teaching.controller.TeacherStudentController;
import com.smartcourse.backend.teaching.dto.TeachingRequests.*;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:roster;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class RosterIntegrityTest {
    @Autowired ClassController classes;
    @Autowired TeacherStudentController students;
    @Autowired TeachingClassRepository records;
    @Autowired UserRepository users;
    @Autowired CourseResourceRepository resources;
    @Autowired FoundationStudentRepository library;
    @Autowired TeacherCourseAccess access;
    @Autowired AuthController auth;
    @MockitoBean VerificationCodeService codes;

    private String teacher(String name) {
        User user = new User();
        user.setRealName(name);
        user.setUsername(name);
        user.setUserType("TEACHER");
        user.setStatus("ENABLED");
        user.setPasswordHash("unused");
        return "Bearer user-" + users.saveAndFlush(user).getId();
    }

    private Long create(String owner, String title, String name) {
        var data = classes.createClass(owner, new CreateClassRequest(null, name, "秋",
                title, null, null, null, null, null, null, null, null, null, null, null, null));
        return (Long) data.getData().get("id");
    }

    private UpdateClassRequest rename(String title) {
        return new UpdateClassRequest(null, null, title, null, null, null, null, null,
                null, null, null, null, null, null, null, null);
    }

    private CreateTeacherStudentRequest student(Long classId, String studentNo) {
        return new CreateTeacherStudentRequest("示例成员", studentNo, null, null, null, null, classId, null);
    }

    @Test
    void anchorsArePerTeacherAndCourseEvenOnPageTwoAndAfterRename() {
        String owner = teacher("subjects");
        Long anchor = create(owner, "Python", "一班");
        Long group = create(owner, " Python ", "二班");
        Long other = create(owner, "Java", "一班");
        Long another = create(teacher("subjects2"), "Python", "一班");
        assertThat(classes.listClasses(owner, 2, 1).getData().getRecords().get(0)).containsEntry("courseId", anchor);
        assertThatThrownBy(() -> classes.deleteClass(owner, other)).hasMessageContaining("首个");
        assertThatThrownBy(() -> classes.updateClass(owner, group, rename("Else"))).hasMessageContaining("课程管理");
        assertThatThrownBy(() -> classes.updateClass(owner, anchor, rename("Java"))).hasMessageContaining("同名");
        classes.updateClass(owner, anchor, rename("Data"));
        assertThat(records.findById(group).orElseThrow().getCourseInfoJson()).contains("Data");
        assertThat(classes.getClassDetail(owner, group).getData()).containsEntry("courseId", anchor);
        assertThat(records.findById(another).orElseThrow().getCourseInfoJson()).contains("Python");
        assertThatThrownBy(() -> access.requireTeacher(owner, group)).hasMessageContaining("课程 ID");
        assertThatThrownBy(() -> access.requireTeacher(owner, another)).hasMessageContaining("无权");
    }

    @Test
    void enrollmentAndRemovalAreScopedAndInitialRegistrationKeepsOriginalMembership() {
        String owner = teacher("rosters");
        String stranger = teacher("stranger");
        Long a = create(owner, "Python", "11班");
        Long b = create(owner, "Python", "1班");
        assertThatThrownBy(() -> students.createStudent(stranger, student(b, "blocked"))).isInstanceOf(BusinessException.class);
        assertThat(users.findByUsernameAndDeletedFalse("blocked")).isEmpty();
        Long id = (Long) students.createStudent(owner, student(a, "demo-s1")).getData().get("id");
        assertThat(students.createStudent(owner, student(b, "demo-s1")).getData()).containsEntry("id", id);
        assertThat(students.getStudent(owner, id).getData()).containsEntry("classIds", List.of(a, b)).containsEntry("className", "11班、1班");
        assertThatThrownBy(() -> students.removeStudentFromTeacherClasses(owner, null, id)).hasMessageContaining("多个班级");
        assertThatThrownBy(() -> classes.removeStudent(stranger, b, id)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> classes.listStudents(stranger, b, 1, 10)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> classes.addStudent(stranger, a, new AddClassStudentRequest(id, null))).hasMessageContaining("无权");
        assertThatThrownBy(() -> classes.deleteClass(owner, b)).hasMessageContaining("成员");
        students.removeStudentFromTeacherClasses(owner, b, id);
        assertThat(students.getStudent(owner, id).getData()).containsEntry("classIds", List.of(a));
        assertThat(users.findById(id).orElseThrow().getStatus()).isEqualTo("INVITED");
        String mail = "demo-s1@example.invalid";
        auth.register(new RegisterRequest("STUDENT", "示例学校", "demo-s1", null,
                mail, "unit-test", "test-password", "test-password", "示例成员"));
        verify(codes).verifyAndConsume(mail, "REGISTER", "unit-test");
        String token = (String) auth.login(new LoginRequest("demo-s1", "test-password")).getData().get("token");
        assertThat(token).isEqualTo("user-" + id);
        assertThat(classes.getStudentClasses("Bearer " + token).getData()).singleElement()
                .satisfies(item -> assertThat(item).containsEntry("id", a));
        assertThatThrownBy(() -> students.searchAllStudents("Bearer " + token, "")).isInstanceOf(BusinessException.class);
    }

    @Test
    void reusingAFoundationStudentDoesNotOverwriteTheirCurrentProfile() {
        String owner = teacher("library-teacher");
        String other = teacher("other-library-teacher");
        Long a = create(owner, "Python", "甲班");
        Long b = create(other, "Java", "乙班");
        Long id = (Long) students.createStudent(owner, student(a, "demo-library")).getData().get("id");
        var update = new UpdateTeacherStudentRequest(null, null, null, "新院系", "新专业");
        students.updateStudent(owner, id, update);
        var entry = new FoundationStudent();
        entry.setStudentNo("demo-library");
        entry.setRealName("示例成员");
        entry.setSchool("示例学校");
        entry.setMajor("旧专业");
        entry.setCollege("旧院系");
        entry.setBoundUserId(id);
        Long key = library.saveAndFlush(entry).getId();
        var fromLibrary = new AddClassStudentRequest(null, key);
        assertThat(classes.addStudent(other, b, fromLibrary).getData().getStudentId()).isEqualTo(id);
        assertThatThrownBy(() -> classes.addStudent(owner, a, fromLibrary)).hasMessageContaining("已在");
        assertThatThrownBy(() -> students.updateStudent(other, id, update)).hasMessageContaining("共享档案");
        assertThat(students.getStudent(owner, id).getData()).containsEntry("major", "新专业")
                .containsEntry("college", "新院系").containsEntry("classIds", List.of(a));
    }

    @Test
    void invalidMetadataCannotBeOverwrittenOrDeletedByRenamingAClass() {
        String owner = teacher("legacy-teacher");
        Long id = create(owner, "课程", "旧班名");
        var row = records.findById(id).orElseThrow();
        row.setCourseInfoJson("{broken");
        records.saveAndFlush(row);
        assertThatThrownBy(() -> classes.updateClass(owner, id, rename("新标题"))).hasMessageContaining("已保留");
        assertThat(records.findById(id).orElseThrow().getCourseInfoJson()).isEqualTo("{broken");
    }

    @Test
    void classCountsAndRostersExcludeDeletedAccounts() {
        String owner = teacher("counts-teacher");
        Long id = create(owner, "Python", "班级");
        Long student = (Long) students.createStudent(owner, student(id, "demo-gone")).getData().get("id");
        students.createStudent(owner, student(id, "demo-visible"));
        User removed = users.findById(student).orElseThrow();
        removed.setDeleted(true);
        users.saveAndFlush(removed);
        assertThat(classes.getClassDetail(owner, id).getData()).containsEntry("studentCount", 1);
        assertThat(classes.listClasses(owner, 1, 10).getData().getRecords()).singleElement()
                .satisfies(item -> assertThat(item).containsEntry("studentCount", 1));
        assertThat(classes.listStudents(owner, id, 1, 10).getData().getTotal()).isEqualTo(1);
        assertThat(students.listStudents(owner, 1, 10, "", null, "").getData().getRecords()).singleElement()
                .satisfies(item -> assertThat(item).containsEntry("studentNo", "demo-visible"));
    }

    @Test
    void secondaryClassWithResourcesCannotBeDeletedEvenWithAnEmptyRoster() {
        String owner = teacher("files-teacher");
        create(owner, "课程", "甲班");
        Long target = create(owner, "课程", "乙班");
        var file = new CourseResource();
        file.setClassId(target);
        file.setUploaderId(access.teacherId(owner));
        file.setResourceTitle("乙班资料");
        file.setResourceType("PDF");
        file.setDownloadEnabled(true);
        file.setPreviewStatus("READY");
        file.setSortOrder(0);
        resources.saveAndFlush(file);
        assertThatThrownBy(() -> classes.deleteClass(owner, target)).hasMessageContaining("教学内容");
        assertThat(classes.getClassDetail(owner, target).getData()).containsEntry("id", target);
        file.setDeleted(true);
        resources.saveAndFlush(file);
        classes.deleteClass(owner, target);
        assertThatThrownBy(() -> classes.getClassDetail(owner, target)).hasMessageContaining("不存在");
    }

    private MockMultipartFile csv(String data) {
        return new MockMultipartFile("file", "demo.csv", "text/csv", data.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void csvDoesNotInventAccountsForUnknownAmbiguousOrMismatchedClassNames() throws Exception {
        String owner = teacher("uploads");
        Long target = create(owner, "Python", "同名");
        create(owner, "Java", "同名");
        var rows = csv("姓名,学号,班级\n示例甲,missing,未知\n示例乙,ambiguous,同名\n");
        assertThat(students.importStudents(owner, null, rows).getData())
                .containsEntry("successCount", 0).containsEntry("skippedCount", 2);
        assertThat(users.findByUsernameAndDeletedFalse("missing")).isEmpty();
        assertThat(users.findByUsernameAndDeletedFalse("ambiguous")).isEmpty();
        var result = students.importStudents(owner, target, csv("姓名,学号,班级\n示例甲,rejected,其他\n示例乙,accepted,\n"
                + "示例乙,accepted,同名\n示例丙,accepted,同名\n示例丁,last,同名\n"));
        assertThat(result.getData()).containsEntry("successCount", 2).containsEntry("skippedCount", 3);
        assertThat(users.findByUsernameAndDeletedFalse("rejected")).isEmpty();
        assertThat(users.findByUsernameAndDeletedFalse("accepted").orElseThrow().getRealName()).isEqualTo("示例乙");
        assertThat(classes.listStudents(owner, target, 2, 1).getData().getRecords()).hasSize(1);
        assertThat(classes.listStudents(owner, target, 2, 1).getData().getTotal()).isEqualTo(2);
        classes.archiveClass(owner, target);
        assertThatThrownBy(() -> students.importStudents(owner, target, rows)).hasMessageContaining("关闭");
    }
}
