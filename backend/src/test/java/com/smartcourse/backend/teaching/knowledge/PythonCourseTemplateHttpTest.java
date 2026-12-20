package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.teaching.RegisteredTeacherTest;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.GlobalExceptionHandler;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.PythonMapController;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.PythonCourse;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:python_course_template;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/python-course-test/uploads",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class PythonCourseTemplateHttpTest extends RegisteredTeacherTest {
    private static final String ROUTE = "/api/knowledge/v1/python-template";
    @Autowired PythonMapController controller;
    @Autowired PythonMap template;
    @Autowired GraphQueries queries;
    @Autowired TeachingClassRepository classes;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired KnowledgeEdgeRepository edges;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void bothHttpScopesAreReadOnlyUntilConfirmedAndPersistExactlyThePreview() throws Exception {
        long firstId = anotherTeacher();
        String first = "Bearer user-" + firstId;
        Long lesson = room(firstId, PythonCourse.TITLE, "OPEN");
        mvc.perform(get(ROUTE).header("Authorization", first).param("courseId", lesson.toString()))
                .andExpect(jsonPath("$.data.nodes.length()").value(12))
                .andExpect(jsonPath("$.data.edges.length()").value(16));
        mvc.perform(post(ROUTE).header("Authorization", first).param("courseId", lesson.toString())
                        .param("expectedVersion", "0"))
                .andExpect(jsonPath("$.code").value(200));
        assertThat(nodes.findByCourseIdAndDeletedFalse(lesson)).hasSize(12).allSatisfy(n -> {
            assertThat(n.getParentId()).isNull();
            assertThat(n.getLevel()).isZero();
        });
        assertThat(edges.inCourse(lesson)).hasSize(16);

        String auth = teacherAuth;
        Long course = room(teacherId, PythonCourse.TITLE, "OPEN");
        Long second = room(teacherId, PythonCourse.TITLE, "OPEN");
        mvc.perform(get(ROUTE).header("Authorization", auth).param("courseId", course.toString()).param("scope", "course"))
                .andExpect(jsonPath("$.data.nodes.length()").value(126))
                .andExpect(jsonPath("$.data.edges.length()").value(345))
                .andExpect(jsonPath("$.data.nodes[108].nodeCode").value("PU13"))
                .andExpect(jsonPath("$.data.nodes[117].nodeCode").value("PU14"))
                .andExpect(jsonPath("$.data.nodes[125].nodeCode").value("AI16"))
                .andExpect(jsonPath("$.data.nodes[6].nodeCode").value("PY07"))
                .andExpect(jsonPath("$.data.nodes[6].parentId").value(-105))
                .andExpect(jsonPath("$.data.nodes[104].nodeCode").value("PU09"))
                .andExpect(jsonPath("$.data.graphVersion").value(0));
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).isEmpty();
        assertThat(queries.graph(auth, course).get("graphVersion")).isEqualTo(0L);
        mvc.perform(post(ROUTE).header("Authorization", auth).param("courseId", course.toString())
                        .param("scope", "course").param("expectedVersion", "0"))
                .andExpect(jsonPath("$.code").value(200));
        var savedNodes = nodes.findByCourseIdAndDeletedFalse(course);
        var savedLinks = edges.inCourse(course);
        assertThat(savedNodes).hasSize(126).allSatisfy(n -> {
            assertThat(n.getId()).isPositive();
            assertThat(n.getCourseId()).isEqualTo(course);
            assertThat(n.getSourceType()).isEqualTo("TEMPLATE");
            assertThat(n.getStatus()).isEqualTo("CONFIRMED");
        });
        assertThat(savedLinks).hasSize(345).allSatisfy(link -> {
            assertThat(link.getId()).isPositive();
            assertThat(link.getSourceNodeId()).isPositive();
            assertThat(link.getTargetNodeId()).isPositive();
        });
        assertThat(nodes.findByCourseIdAndDeletedFalse(second)).isEmpty();
        var preview = PythonMap.courseTemplate(course);
        assertThat(parentCodes(savedNodes)).isEqualTo(parentCodes(preview.nodes()));
        assertThat(signatures(savedNodes, savedLinks)).containsExactlyInAnyOrderElementsOf(
                signatures(preview.nodes(), preview.edges()));
        assertThat(queries.graph(auth, course).get("graphVersion")).isEqualTo(1L);

        // Neither a stale client nor one that just refreshed may append or overwrite the graph.
        for (String version : List.of("0", "1")) {
            mvc.perform(post(ROUTE).header("Authorization", auth).param("courseId", course.toString())
                            .param("scope", "course").param("expectedVersion", version))
                    .andExpect(jsonPath("$.code").value(409));
        }
        assertThat(queries.graph(auth, course).get("graphVersion")).isEqualTo(1L);
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(126);
        assertThat(edges.inCourse(course)).hasSize(345);
        assertThat(nodes.findByCourseIdAndDeletedFalse(lesson)).hasSize(12);
    }

    @Test
    void rejectsUnapprovedScopesWrongIdentityAndUnavailableCoursesWithoutCreatingARevision() {
        String auth = teacherAuth;
        long otherId = anotherTeacher();
        String foreign = "Bearer user-" + otherId;
        Long course = room(teacherId, PythonCourse.TITLE, "OPEN");
        Long otherRoom = room(teacherId, PythonCourse.TITLE, "OPEN");
        Long archived = room(otherId, PythonCourse.TITLE, "ARCHIVED");
        Long unrelated = room(teacherId, "另一门课程", "OPEN");
        rejects(400, () -> template.initialize(auth, course, 0L, "unknown"));
        rejects(400, () -> template.preview(auth, course, "unknown"));
        rejects(400, () -> template.initialize(auth, course, null, "course"));
        rejects(403, () -> template.preview(foreign, course, "course"));
        rejects(403, () -> template.initialize(foreign, course, 0L, "course"));
        rejects(403, () -> template.initialize(auth, otherRoom, 0L, "course"));
        rejects(409, () -> template.initialize(foreign, archived, 0L, "course"));
        rejects(400, () -> template.initialize(auth, unrelated, 0L, "course"));
        rejects(409, () -> template.initialize(auth, course, 5L, "course"));
        for (Long id : List.of(course, archived, unrelated)) {
            assertThat(nodes.findByCourseIdAndDeletedFalse(id)).isEmpty();
            assertThat(queries.graph(id.equals(archived) ? foreign : auth, id).get("graphVersion"))
                    .isEqualTo(0L);
        }
    }

    private static void rejects(int code, Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getCode()).isEqualTo(code));
    }

    private static Map<String, String> parentCodes(List<KnowledgeNode> group) {
        var byId = group.stream().collect(Collectors.toMap(KnowledgeNode::getId, Function.identity()));
        return group.stream().filter(n -> n.getParentId() != null).collect(Collectors.toMap(
                KnowledgeNode::getNodeCode, n -> byId.get(n.getParentId()).getNodeCode()));
    }

    private static List<String> signatures(List<KnowledgeNode> group, List<KnowledgeEdge> relations) {
        var codes = group.stream().collect(Collectors.toMap(KnowledgeNode::getId, KnowledgeNode::getNodeCode));
        return relations.stream().map(e -> codes.get(e.getSourceNodeId()) + " " + e.getRelationType()
                + " " + codes.get(e.getTargetNodeId())).toList();
    }

    private Long room(long teacher, String title, String status) {
        var room = new TeachingClass();
        room.setTeacherId(teacher);
        room.setClassName("合成教学班");
        room.setCourseInfoJson("{\"courseName\":\"" + title + "\"}");
        room.setStatus(status);
        room.setSemester("秋");
        return classes.saveAndFlush(room).getId();
    }
}
