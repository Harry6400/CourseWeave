package com.smartcourse.backend;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.controller.ClassController;
import com.smartcourse.backend.controller.KnowledgeController;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.repository.TeachingClassRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:foundation;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class TeacherFoundationTest {
    @Autowired TeachingClassRepository classes;
    @Autowired KnowledgeController knowledge;
    @Autowired ClassController controller;
    @Autowired RequestMappingHandlerMapping requestMappingHandlerMapping;

    @Test
    void twoClassesShareOneCourseAfterReload() {
        String title = "Python编程与数据分析基础";
        String json = "{\"courseName\":\"" + title + "\"}";
        for (String name : new String[]{"一班", "二班"}) {
            TeachingClass item = new TeachingClass();
            item.setTeacherId(10L);
            item.setCourseInfoJson(json);
            item.setClassName(name);
            item.setSemester("秋季");
            item.setStatus("OPEN");
            classes.saveAndFlush(item);
        }
        var rows = classes.findByTeacherIdAndDeletedFalse(10L);
        assertThat(rows).hasSize(2).allMatch(row -> json.equals(row.getCourseInfoJson()));
        Long first = rows.get(0).getId();
        assertThat(knowledge.getTeacherCourses("Bearer user-10").getData()).singleElement()
                .satisfies(course -> assertThat(course).containsEntry("id", first).containsEntry("courseName", title));
        assertThatThrownBy(() -> controller.deleteClass("Bearer user-10", first))
                .isInstanceOf(BusinessException.class);
        controller.deleteClass("Bearer user-10", rows.get(1).getId());
        assertThat(classes.findByTeacherIdAndDeletedFalse(10L)).hasSize(1);
    }

    @Test
    void onlyTeacherFoundationEndpointsAreRegistered() {
        var paths = requestMappingHandlerMapping.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPatternValues().stream())
                .filter(path -> path.startsWith("/api/")).toList();
        assertThat(paths).contains("/api/classes", "/api/teacher/students", "/api/resources", "/api/knowledge/graph")
                .allMatch(path -> path.matches("/api/(auth|classes|foundation|teacher/students|resources|files|videos|video-logs|knowledge|ai/(knowledge-extract|knowledge-graph-draft|course-catalog-draft|results))(/.*)?"));
    }
}
