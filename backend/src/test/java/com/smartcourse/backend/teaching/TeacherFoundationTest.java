package com.smartcourse.backend.teaching;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.controller.ClassController;
import com.smartcourse.backend.teaching.controller.KnowledgeController;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import org.junit.jupiter.api.Test;
import com.smartcourse.backend.teaching.service.AiChatService;
import com.smartcourse.backend.teaching.service.GraphImportService;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.contains;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:foundation;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class TeacherFoundationTest {
    @Autowired UserRepository users;
    @Autowired TeachingClassRepository classes;
    @Autowired KnowledgeController knowledge;
    @Autowired ClassController controller;
    @Autowired RequestMappingHandlerMapping requestMappingHandlerMapping;

    @MockitoBean AiChatService chat;
    @Autowired GraphImportService imports;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired KnowledgeEdgeRepository edges;

    @Test
    void onlyOwnerCanConfirmOnceAndTheQuoteSurvives() {
        TeachingClass course = new TeachingClass();
        course.setTeacherId(TeacherFixture.registered(users).getId());
        course.setClassName("Demo");
        course.setSemester("秋季");
        course.setStatus("OPEN");
        Long id = classes.saveAndFlush(course).getId();
        var file = new MockMultipartFile("file", "chapter.md", "text/markdown",
                "Python variables".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        when(chat.generateKnowledgeGraphDraft(contains("Python variables"))).thenReturn("""
           {"nodes":[{"name":"Variables","code":"B","level":1,"parentCode":"A","sourceIndex":1,"quote":"variables"},
                     {"name":"Python","code":"A","level":0,"sourceIndex":1,"quote":"Python"}],
            "edges":[{"sourceCode":"A","targetCode":"B","relationType":"CONTAINS"}]}
           """);
        String owner = "Bearer user-" + course.getTeacherId();
        String stranger = "Bearer user-" + TeacherFixture.registered(users).getId();
        var preview = imports.preview(owner, id, file);
        assertThatThrownBy(() -> imports.confirm(stranger, id, preview.id())).hasMessageContaining("无权");
        assertThat(nodes.findByCourseIdAndDeletedFalse(id)).isEmpty();
        imports.confirm(owner, id, preview.id());
        assertThatThrownBy(() -> knowledge.graph(null, id)).hasMessageContaining("登录");
        assertThatThrownBy(() -> knowledge.graph(stranger, id)).hasMessageContaining("无权");
        assertThat(knowledge.graph(owner, id).getData()).containsKeys("nodes", "edges");
        var graph = nodes.findByCourseIdAndDeletedFalse(id);
        assertThat(graph).hasSize(2);
        var child = graph.stream().filter(n -> n.getNodeCode().equals("B")).findFirst().orElseThrow();
        assertThat(child.getSourceQuote()).isEqualTo("variables");
        assertThat(child.getSourceLocation()).isEqualTo("第1段");
        assertThat(edges.findByDeletedFalse()).anyMatch(e -> e.getTargetNodeId().equals(child.getId())
                && e.getSourceNodeId().equals(child.getParentId()));
        assertThatThrownBy(() -> imports.confirm(owner, id, preview.id())).hasMessageContaining("失效");
        assertThatThrownBy(() -> imports.preview(owner, id, file)).hasMessageContaining("已有图谱");
    }

    @Test
    void twoClassesShareOneCourseAfterReload() {
        Long teacher = TeacherFixture.registered(users).getId();
        String owner = "Bearer user-" + teacher;
        String title = "Python编程与数据分析基础";
        String json = "{\"courseName\":\"" + title + "\"}";
        for (String name : new String[]{"一班", "二班"}) {
            TeachingClass item = new TeachingClass();
            item.setTeacherId(teacher);
            item.setCourseInfoJson(json);
            item.setClassName(name);
            item.setSemester("秋季");
            item.setStatus("OPEN");
            classes.saveAndFlush(item);
        }
        var rows = classes.findByTeacherIdAndDeletedFalse(teacher);
        assertThat(rows).hasSize(2).allMatch(row -> json.equals(row.getCourseInfoJson()));
        Long first = rows.get(0).getId();
        assertThat(knowledge.getTeacherCourses(owner).getData()).singleElement()
                .satisfies(course -> assertThat(course).containsEntry("id", first).containsEntry("courseName", title));
        assertThatThrownBy(() -> controller.deleteClass(owner, first))
                .isInstanceOf(BusinessException.class);
        controller.deleteClass(owner, rows.get(1).getId());
        assertThat(classes.findByTeacherIdAndDeletedFalse(teacher)).hasSize(1);
    }

    @Test
    void teacherOwnershipCannotSubstituteForAnActiveTeacherAccount() {
        var account = TeacherFixture.registered(users);
        var tc = new TeachingClass();
        tc.setTeacherId(account.getId());
        tc.setClassName("权限测试班");
        tc.setSemester("秋季");
        tc.setStatus("OPEN");
        Long courseId = classes.saveAndFlush(tc).getId();
        String owner = "Bearer user-" + account.getId();
        assertThat(knowledge.getTeacherCourses(owner).getData()).hasSize(1);

        account.setStatus("DISABLED");
        users.saveAndFlush(account);
        assertThatThrownBy(() -> knowledge.getTeacherCourses(owner)).hasMessageContaining("账号");
        assertThatThrownBy(() -> knowledge.graph(owner, courseId)).hasMessageContaining("账号");
        assertThatThrownBy(() -> imports.preview(owner, courseId, null)).hasMessageContaining("账号");
        org.mockito.Mockito.verifyNoInteractions(chat);

        account.setStatus("ENABLED");
        account.setUserType("STUDENT");
        users.saveAndFlush(account);
        assertThatThrownBy(() -> knowledge.graph(owner, courseId)).hasMessageContaining("账号");

        account.setUserType("TEACHER");
        account.setDeleted(true);
        users.saveAndFlush(account);
        assertThatThrownBy(() -> knowledge.getTeacherCourses(owner)).hasMessageContaining("账号");
    }

    @Test
    void teachingDoesNotRegisterAssessmentEndpoints() {
        var paths = requestMappingHandlerMapping.getHandlerMethods().entrySet().stream()
                .filter(entry -> entry.getValue().getBeanType().getPackageName().startsWith("com.smartcourse.backend.teaching."))
                .map(java.util.Map.Entry::getKey)
                .flatMap(mapping -> mapping.getPatternValues().stream())
                .filter(path -> path.startsWith("/api/")).toList();
        assertThat(paths).contains("/api/classes", "/api/teacher/students", "/api/resources", "/api/knowledge/graph")
                .allMatch(path -> path.matches("/api/(auth|classes|foundation|teacher/students|resources|files|videos|video-logs|knowledge|ai/(knowledge-extract|knowledge-graph-draft|course-catalog-draft|results))(/.*)?"));
    }
}
