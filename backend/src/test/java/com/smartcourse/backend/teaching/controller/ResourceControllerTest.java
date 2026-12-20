package com.smartcourse.backend.teaching.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.PageResult;
import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.TeacherFixture;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateResourceRequest;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.KnowledgeGraphService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:resourceController;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ResourceControllerTest {
    @TempDir static Path folder;

    @DynamicPropertySource
    static void files(DynamicPropertyRegistry registry) {
        registry.add("file.upload-dir", () -> folder.toString());
    }

    @Autowired ResourceController controller;
    @Autowired EditionController editions;
    @Autowired UserRepository users;
    @Autowired TeachingClassRepository classes;
    @Autowired ClassStudentRepository memberships;
    @Autowired KnowledgeGraphService graph;

    private Long teacher;
    private Long classId;
    private String auth;

    @BeforeEach
    void prepareClass() {
        var account = TeacherFixture.registered(users);
        account.setRealName("王老师");
        teacher = users.saveAndFlush(account).getId();
        auth = token(teacher);
        classId = group(teacher, "软件2301班");
    }

    private static String token(Long id) {
        return "Bearer user-" + id;
    }

    private Long group(Long owner, String name) {
        var group = new TeachingClass();
        group.setTeacherId(owner);
        group.setClassName(name);
        group.setSemester("秋季");
        group.setStatus("OPEN");
        group.setCourseInfoJson("""
                {"courseName":"Python","catalogNodes":[{"id":11,"title":"序列","nodeType":"章"}]}
                """);
        return classes.saveAndFlush(group).getId();
    }

    private Long node(String name) {
        return graph.createNode(auth, new CreateKnowledgeNodeRequest(
                classId, null, name, null, null, null, null, null)).getId();
    }

    private MockMultipartFile pdf() {
        return new MockMultipartFile("file", "python-list.pdf", "application/pdf",
                "pdf-content".getBytes(StandardCharsets.UTF_8));
    }

    private Long upload(Long owner, Long target, String title) {
        return controller.createTeachingResource(token(owner), target, null, owner, title, "PDF",
                null, null, true, null, pdf()).getData().getId();
    }

    private PageResult<CourseResource> page(String authorization, int page, int size) {
        return controller.pageResources(authorization, null, null, null, null, null, page, size).getData();
    }

    @Test
    void createResourceCanReceiveSwaggerFileUpload() {
        Long a = node("列表");
        Long b = node("切片");
        var saved = controller.createTeachingResource(auth, classId, 11L, teacher, "Python 列表基础", "PDF",
                600, List.of(a, b), true, null, pdf()).getData();
        var resource = controller.getResource(auth, saved.getId()).getData();
        assertThat(resource.getClassId()).isEqualTo(classId);
        assertThat(resource.getUploaderId()).isEqualTo(teacher);
        assertThat(resource.getResourceTitle()).isEqualTo("Python 列表基础");
        assertThat(resource.getResourceType()).isEqualTo("PDF");
        assertThat(resource.getFileUrl()).startsWith("/uploads/");
        assertThat(folder.resolve(resource.getFileUrl().substring("/uploads/".length()))).hasContent("pdf-content");
        assertThat(resource.getFileName()).isEqualTo("python-list.pdf");
        assertThat(resource.getFileSize()).isEqualTo(11L);
        assertThat(resource.getMimeType()).isEqualTo("application/pdf");
        assertThat(resource.getDurationSeconds()).isEqualTo(600);
        assertThat(resource.getKnowledgeNodeIdsJson()).isEqualTo("[" + a + "," + b + "]");
        assertThat(resource.getDownloadEnabled()).isTrue();

        controller.updateResource(auth, saved.getId(),
                new UpdateResourceRequest("列表基础", null, null, null, null, null, null, null, null, null));
        assertThat(controller.getResource(auth, saved.getId()).getData().getCatalogNodeId()).isEqualTo(11L);
        controller.updateResource(auth, saved.getId(),
                new UpdateResourceRequest(null, null, 0L, null, null, null, null, null, null, null));
        assertThat(controller.getResource(auth, saved.getId()).getData().getCatalogNodeId()).isNull();
    }

    @Test
    void listResourcesReturnsDisplayClassAndUploaderNames() {
        var doc = new MockMultipartFile("file", "材料.docx", "application/octet-stream", new byte[]{1});
        controller.createTeachingResource(auth, classId, null, teacher, "平时练习", "DOC",
                null, null, true, null, doc);
        assertThat(page(auth, 1, 10).getRecords()).singleElement().satisfies(item -> {
            assertThat(item.getClassName()).isEqualTo("软件2301班");
            assertThat(item.getUploaderName()).isEqualTo("王老师");
        });
    }

    @Test
    void listResourcesOnlyReturnsCurrentTeacherResources() {
        Long other = TeacherFixture.registered(users).getId();
        Long first = upload(teacher, classId, "自己的资料");
        upload(other, group(other, "软件2301班"), "其他老师资料");
        Long newest = upload(teacher, group(teacher, "软件2302班"), "二班资料");
        var firstPage = page(auth, 1, 1);
        assertThat(firstPage.getTotal()).isEqualTo(2L);
        assertThat(firstPage.getRecords()).extracting(CourseResource::getId).containsExactly(newest);
        var secondPage = page(auth, 2, 1);
        assertThat(secondPage.getPage()).isEqualTo(2);
        assertThat(secondPage.getPageSize()).isEqualTo(1);
        assertThat(secondPage.getTotal()).isEqualTo(2L);
        assertThat(secondPage.getRecords()).extracting(CourseResource::getId).containsExactly(first);
        assertThat(page(auth, 3, 1).getRecords()).isEmpty();
    }

    @Test
    void listResourcesOnlyReturnsCurrentStudentClassResources() {
        var student = new User();
        student.setUserType("STUDENT");
        student.setUsername(UUID.randomUUID().toString());
        student.setRealName("示例学生");
        student.setPasswordHash("unused");
        student.setStatus("ENABLED");
        Long studentId = users.saveAndFlush(student).getId();
        var relation = new ClassStudent();
        relation.setClassId(classId);
        relation.setStudentId(studentId);
        relation.setJoinedAt(LocalDateTime.now());
        relation.setStatus("ACTIVE");
        memberships.saveAndFlush(relation);
        Long own = upload(teacher, classId, "所在班级资料");
        Long other = upload(teacher, group(teacher, "软件2302班"), "同一课程其他班级资料");

        String studentAuth = token(studentId);
        var resources = page(studentAuth, 1, 10);
        assertThat(resources.getTotal()).isEqualTo(1L);
        assertThat(resources.getRecords()).extracting(CourseResource::getId).containsExactly(own);
        assertThat(controller.getResource(studentAuth, own).getData().getId()).isEqualTo(own);
        assertThatThrownBy(() -> controller.getResource(studentAuth, other)).hasMessageContaining("不存在");

        relation.setStatus("INACTIVE");
        memberships.saveAndFlush(relation);
        assertThat(page(studentAuth, 1, 10).getRecords()).isEmpty();
        assertThatThrownBy(() -> controller.getResource(studentAuth, own)).hasMessageContaining("不存在");
    }

    @Test
    void legacyClassNameMatchingCourseTitleDoesNotCrossCourseBoundary() {
        var oldGroup = classes.findById(group(teacher, "Python")).orElseThrow();
        oldGroup.setCourseInfoJson("{}");
        classes.saveAndFlush(oldGroup);
        Long own = upload(teacher, classId, "本课");
        Long other = upload(teacher, oldGroup.getId(), "同名旧班");
        assertThat(controller.pageResources(auth, null, classId, null, null, null, 1, 20)
                .getData().getRecords()).extracting(CourseResource::getId).containsExactly(own);
        assertThat(controller.pageResources(auth, null, oldGroup.getId(), null, null, null, 1, 20)
                .getData().getRecords()).extracting(CourseResource::getId).containsExactly(other);
    }

    @Test
    void paginationCountsAuthorizedFilesOnlyAndEditionsCannotBypassAudienceRules() {
        Long second = group(teacher, "软件2302班");
        User student = TeacherFixture.registered(users);
        student.setUserType("STUDENT");
        Long studentId = users.saveAndFlush(student).getId();
        var relation = new ClassStudent();
        relation.setClassId(second);
        relation.setStudentId(studentId);
        relation.setJoinedAt(LocalDateTime.now());
        relation.setStatus("ACTIVE");
        memberships.saveAndFlush(relation);
        String studentAuth = token(studentId);

        Long legacy = upload(teacher, second, "班级文件");
        Long shared = editions.upload(auth, classId, "已发布文件", "PDF", null, null, List.of(second),
                List.of(), null, true, false, false, pdf(), null).getData().id();
        Long draft = editions.upload(auth, classId, "教师文件", "PDF", null, null, null, true, null,
                List.of(), null, true, false, false, pdf(), null).getData().id();
        var visible = controller.pageResources(studentAuth, second, null, null, "PDF", "文件", 1, 1).getData();
        assertThat(visible.getTotal()).isEqualTo(2);
        assertThat(visible.getRecords()).extracting(CourseResource::getId).containsExactly(shared);
        assertThat(page(studentAuth, 2, 1).getRecords()).extracting(CourseResource::getId).containsExactly(legacy);
        assertThat(page(auth, 1, 10).getTotal()).isEqualTo(3);
        assertThatThrownBy(() -> controller.getResource(studentAuth, draft)).hasMessageContaining("不存在");
        assertThatThrownBy(() -> controller.previewResource(draft, studentAuth)).hasMessageContaining("不存在");
        assertThatThrownBy(() -> controller.updateResource(auth, shared,
                new UpdateResourceRequest("绕过版本编辑", null, null, null, null, null, null, null, null, null)))
                .hasMessageContaining("核对版本");
    }

    @Test
    void resourceMutationRequiresCurrentTeacherClass() {
        Long other = TeacherFixture.registered(users).getId();
        Long otherClass = group(other, "其他老师的班级");
        var resource = controller.createTeachingResource(auth, classId, null, other, "后端绑定老师", "PDF",
                null, null, true, null, pdf()).getData();
        assertThat(resource.getUploaderId()).isEqualTo(teacher);
        assertThatThrownBy(() -> controller.createTeachingResource(auth, otherClass, null, teacher,
                "越权资源", "PDF", null, null, true, null, pdf()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("无权");
        assertThat(page(token(other), 1, 10).getRecords()).isEmpty();
    }
}
