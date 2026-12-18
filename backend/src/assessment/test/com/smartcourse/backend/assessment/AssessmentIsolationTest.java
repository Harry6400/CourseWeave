package com.smartcourse.backend.assessment;

import com.smartcourse.backend.assessment.controller.TeacherGradeController;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:assessment;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class AssessmentIsolationTest {
    @Autowired RequestMappingHandlerMapping mappings;
    @Autowired TeacherGradeController grades;
    @Autowired JdbcTemplate db;

    @Test
    void optionalControllersOwnOnlyAssessmentPaths() {
        var paths = mappings.getHandlerMethods().entrySet().stream()
                .filter(e -> e.getValue().getBeanType().getPackageName().contains(".assessment."))
                .flatMap(e -> e.getKey().getPatternValues().stream()).toList();
        assertThat(paths).contains("/api/tasks", "/api/questions", "/api/papers",
                        "/api/teacher/grades/class-stats", "/api/qa/questions/teacher")
                .allMatch(p -> p.matches("/api/(tasks|submissions|questions|papers|exam-papers|exam-attempts|teacher/grades|qa)(/.*)?"));
    }

    @Test
    void gradeSettingsDoNotOverwriteCourseContent() {
        String original = "{\"courseName\":\"Python\",\"catalog\":[1,2]}";
        db.update("""
                insert into teaching_class (id, class_name, teacher_id, semester, status, course_info_json, deleted)
                values (70, 'A', 31, 'Spring', 'OPEN', ?, false)
                """, original);
        var weights = List.of(Map.of("label", "实验", "value", 100));
        grades.updateCourseGradeSettings("Bearer user-31", "Python", Map.of("weights", weights));
        assertThat(grades.getCourseGradeSettings("Bearer user-31", "Python").getData().get("weights"))
                .isEqualTo(List.of(Map.of("label", "实验", "value", 100.0)));
        assertThat(db.queryForObject("select course_info_json from teaching_class where id=70", String.class))
                .isEqualTo(original);
    }
}
