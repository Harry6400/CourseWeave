package com.smartcourse.backend.teaching.extraction;

import com.smartcourse.backend.teaching.RegisteredTeacherTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.GlobalExceptionHandler;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.AiController;
import com.smartcourse.backend.teaching.dto.GraphSelection;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeEdgeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.GraphImportService;
import com.smartcourse.backend.teaching.service.PythonCourse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:graph_foundation;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/teaching-test-uploads",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class LocalGraphImportTest extends RegisteredTeacherTest {
    @Autowired TeachingClassRepository classes;
    @Autowired GraphImportService imports;
    @Autowired GraphRevisions revisions;
    @Autowired GraphCommands commands;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired KnowledgeEdgeRepository edges;
    @Autowired AiController controller;

    private Long course(long teacher, String status) {
        var group = new TeachingClass();
        group.setTeacherId(teacher);
        group.setClassName("图谱测试班");
        group.setCourseInfoJson("{\"courseName\":\"" + PythonCourse.TITLE + "\"}");
        group.setStatus(status);
        group.setSemester("秋");
        return classes.saveAndFlush(group).getId();
    }

    private MockMultipartFile script() {
        return new MockMultipartFile("file", "lesson.py", "text/plain",
                "a = pd.read_csv('a.csv')\nb = a.dropna()\nc = b.drop_duplicates()".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void localUploadAndSelectiveConfirmationPreserveProvenanceAndDoNotRepeatWrites() throws Exception {
        var id = course(teacherId, "OPEN");
        String auth = teacherAuth;
        var mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
        var response = mvc.perform(multipart("/api/ai/knowledge-graph-draft/local").file(script())
                .param("courseId", id.toString()).header("Authorization", auth))
                .andExpect(jsonPath("$.data.graphVersion").value(0))
                .andExpect(jsonPath("$.data.localReview.matches.length()").value(3))
                .andExpect(jsonPath("$.data.localReview.links[0].kind").value("FLOW"))
                .andExpect(jsonPath("$.data.localReview.links[2].kind").value("SEQUENCE"))
                .andReturn().getResponse().getContentAsByteArray();
        String token = new ObjectMapper().readTree(response).at("/data/id").asText();
        assertThat(nodes.findByCourseIdAndDeletedFalse(id)).isEmpty();
        assertThatThrownBy(() -> imports.confirm(auth, id, token)).isInstanceOf(BusinessException.class);
        var selection = new GraphSelection(List.of("LOCAL-FILE", "LOCAL-MISSING"), List.of(0));
        assertThatThrownBy(() -> imports.confirmSelected("Bearer user-" + anotherTeacher(), id, token, selection))
                .isInstanceOf(BusinessException.class);
        mvc.perform(post("/api/ai/knowledge-graph-draft/" + token + "/confirm-selection")
                .header("Authorization", auth).param("courseId", id.toString()).contentType("application/json")
                .content(new ObjectMapper().writeValueAsBytes(selection))).andExpect(jsonPath("$.code").value(200));
        assertThat(nodes.findByCourseIdAndDeletedFalse(id)).hasSize(2).allSatisfy(n -> {
            assertThat(n.getSourceType()).isEqualTo("LOCAL");
            assertThat(n.getSourceQuote()).isNotBlank();
        });
        assertThat(edges.inCourse(id)).singleElement().satisfies(e -> {
            assertThat(e.getRelationType()).isEqualTo("RELATED");
            assertThat(e.getSourceType()).isEqualTo("LOCAL");
        });
        assertThatThrownBy(() -> imports.confirmSelected(auth, id, token, selection)).isInstanceOf(BusinessException.class);
        assertThat(revisions.current(id)).isOne();
    }

    @Test
    void conflictingSuggestedOrderIsOmittedWithReasonIndexesAligned() {
        var course = course(teacherId, "OPEN");
        String auth = teacherAuth;
        var missing = commands.createNode(auth, new CreateKnowledgeNodeRequest(
                course, null, "缺失值", "M", null, "基础", null, null), 0L).getId();
        var file = commands.createNode(auth, new CreateKnowledgeNodeRequest(
                course, null, "文件读取", "F", null, "基础", null, null), 1L).getId();
        commands.createEdge(auth, new CreateKnowledgeEdgeRequest(missing, file, "PREREQUISITE", BigDecimal.ONE), 2L);
        var preview = imports.localPreview(auth, course, script());
        assertThat(preview.omittedSuggestions()).isOne();
        assertThat(preview.localReview().links()).hasSize(2).hasSameSizeAs(preview.draft().edges());
        assertThat(preview.reused()).containsExactlyInAnyOrder("LOCAL-FILE", "LOCAL-MISSING");
        commands.createNode(auth, new CreateKnowledgeNodeRequest(
                course, null, "绘图", "P", null, "基础", null, null), 3L);
        assertThatThrownBy(() -> imports.confirmSelected(auth, course, preview.id(),
                new GraphSelection(List.of("LOCAL-DEDUP"), List.of()))).isInstanceOf(BusinessException.class);
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(3);
    }

    @Test
    void localPreviewRefusesArchivedClassBeforeReadingAnUpload() {
        Long course = course(teacherId, "CLOSED");
        assertThatThrownBy(() -> imports.localPreview(teacherAuth, course, null)).hasMessageContaining("开放");
    }
}
