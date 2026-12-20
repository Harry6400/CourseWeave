package com.smartcourse.backend.teaching;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.AiController;
import com.smartcourse.backend.teaching.dto.GraphSelection;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.AiChatService;
import com.smartcourse.backend.teaching.service.GraphImportService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:foundation;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class GraphSelectionTest extends RegisteredTeacherTest {
    @Autowired TeachingClassRepository classes;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired KnowledgeEdgeRepository edges;
    @Autowired GraphRevisions revisions;
    @Autowired GraphImportService imports;
    @Autowired TransactionTemplate transaction;
    @Autowired AiController controller;
    @MockitoBean AiChatService chat;

    @Test
    void wireFormatRejectsGraphDataAndCoercion() {
        var mapper = new ObjectMapper();
        for (var body : List.of(
                "[]",
                "{\"nodeCodes\":[\"A\"],\"edgeIndexes\":[4294967296]}",
                "{\"nodeCodes\":[\"A\"],\"edgeIndexes\":[\"0\"]}",
                "{\"nodeCodes\":[\"A\"],\"edgeIndexes\":[null]}",
                "{\"nodeCodes\":[\"A\"],\"edgeIndexes\":[],\"draft\":{}}",
                "{\"nodeCodes\":[1],\"edgeIndexes\":[]}",
                "{\"nodeCodes\":[\"A\"],\"edgeIndexes\":[0.9]}",
                "{\"nodeCodes\":[\"A\"]}")) {
            assertThatThrownBy(() -> GraphSelection.from(mapper.readValue(body, Object.class))).isInstanceOf(BusinessException.class);
        }
    }

    private Long createCourse() {
        var course = new TeachingClass();
        course.setTeacherId(teacherId);
        course.setClassName("Synthetic");
        course.setSemester("秋季");
        course.setStatus("OPEN");
        return classes.saveAndFlush(course).getId();
    }

    private MockMultipartFile sampleFile() {
        var file = new MockMultipartFile("file", "demo.md", "text/markdown",
                "Python merge sort".getBytes(StandardCharsets.UTF_8));
        when(chat.generateKnowledgeGraphDraft(contains("Python merge sort"))).thenReturn("""
                {"nodes":[
                  {"code":"A","name":"Python","sourceIndex":1,"quote":"Python"},
                  {"code":"B","name":"merge","parentCode":"A","level":1,"sourceIndex":1,"quote":"merge"},
                  {"code":"C","name":"sort","sourceIndex":1,"quote":"sort"}],
                 "edges":[{"sourceCode":"A","targetCode":"B","relationType":"RELATED"},
                          {"sourceCode":"B","targetCode":"C","relationType":"PREREQUISITE"}]}
                """);
        return file;
    }

    // Historical imports could write nodes without changing the current graph revision.
    private KnowledgeNode legacyNode(Long course, String code, String name) {
        var node = new KnowledgeNode();
        node.setCourseId(course);
        node.setNodeCode(code);
        node.setNodeName(name);
        node.setLevel(0);
        node.setStatus("CONFIRMED");
        node.setSourceType("MANUAL");
        return nodes.saveAndFlush(node);
    }

    @Test
    void ambiguousNamesAfterTrimmingCannotSilentlyPickOneLegacyNode() {
        Long id = createCourse();
        var first = legacyNode(id, "OLD1", "sort");
        var second = legacyNode(id, "OLD2", " sort ");
        var file = sampleFile();
        assertThatThrownBy(() -> imports.preview(teacherAuth, id, file))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(409))
                .hasMessageContaining("同名知识点有歧义").hasMessageContaining("sort");
        assertThat(revisions.current(id)).isZero();
        assertThat(nodes.findByCourseIdAndDeletedFalse(id)).extracting(KnowledgeNode::getId)
                .containsExactlyInAnyOrder(first.getId(), second.getId());
        assertThat(edges.inCourse(id)).isEmpty();
    }

    @Test
    void newNameCollisionAfterPreviewRequiresReviewAndThenReusesTheOriginalNode() {
        Long id = createCourse();
        var file = sampleFile();
        var pending = imports.preview(teacherAuth, id, file);
        assertThat(pending.reused()).isEmpty();
        var original = legacyNode(id, "OLD", "sort");
        assertThatThrownBy(() -> imports.confirm(teacherAuth, id, pending.id()))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(409))
                .hasMessageContaining("同名知识点已变化");
        assertThat(revisions.current(id)).isEqualTo(pending.graphVersion());
        assertThat(nodes.findByCourseIdAndDeletedFalse(id)).extracting(KnowledgeNode::getId)
                .containsExactly(original.getId());
        assertThat(edges.inCourse(id)).isEmpty();

        var reviewed = imports.preview(teacherAuth, id, file);
        assertThat(reviewed.reused()).containsExactly("C");
        imports.confirm(teacherAuth, id, reviewed.id());
        assertThat(revisions.current(id)).isOne();
        assertThat(nodes.findByCourseIdAndDeletedFalse(id)).extracting(KnowledgeNode::getNodeName)
                .containsExactlyInAnyOrder("Python", "merge", "sort");
        assertThat(edges.inCourse(id)).hasSize(3)
                .anyMatch(edge -> "PREREQUISITE".equals(edge.getRelationType())
                        && original.getId().equals(edge.getTargetNodeId()));
    }

    @Test
    void failedCommitKeepsTheSamePreviewForRetry() {
        Long id = createCourse();
        var preview = imports.preview(teacherAuth, id, sampleFile());
        var selection = new GraphSelection(List.of("A", "B"), List.of(2));
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            imports.confirmSelected(teacherAuth, id, preview.id(), selection);
            nodes.flush();
            assertThat(nodes.findByCourseIdAndDeletedFalse(id)).hasSize(2);
            assertThat(edges.inCourse(id)).hasSize(1);
            assertThat(revisions.current(id)).isOne();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    throw new IllegalStateException("synthetic commit failure");
                }
            });
        })).isInstanceOf(IllegalStateException.class).hasMessage("synthetic commit failure");
        transaction.executeWithoutResult(status -> {
            assertThat(revisions.current(id)).isZero();
            assertThat(nodes.findByCourseIdAndDeletedFalse(id)).isEmpty();
            assertThat(edges.inCourse(id)).isEmpty();
        });

        imports.confirmSelected(teacherAuth, id, preview.id(), selection);
        transaction.executeWithoutResult(status -> {
            assertThat(revisions.current(id)).isOne();
            assertThat(nodes.findByCourseIdAndDeletedFalse(id)).hasSize(2);
            assertThat(edges.inCourse(id)).hasSize(1);
        });
        assertThatThrownBy(() -> imports.confirmSelected(teacherAuth, id, preview.id(), selection))
                .isInstanceOf(BusinessException.class).hasMessageContaining("失效");
    }

    @Test
    void concurrentConfirmationsOfOnePreviewCommitOnlyOneGraph() throws Exception {
        Long id = createCourse();
        var preview = imports.preview(teacherAuth, id, sampleFile());
        var start = new CyclicBarrier(2);
        Callable<Integer> confirm = () -> {
            start.await(10, TimeUnit.SECONDS);
            try {
                imports.confirm(teacherAuth, id, preview.id());
                return 200;
            } catch (BusinessException conflict) {
                return conflict.getCode();
            }
        };
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(confirm);
            var second = pool.submit(confirm);
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        transaction.executeWithoutResult(status -> {
            assertThat(revisions.current(id)).isOne();
            assertThat(nodes.findByCourseIdAndDeletedFalse(id)).hasSize(3);
            assertThat(edges.inCourse(id)).hasSize(3);
        });
    }

    @Test
    void rejectsBrokenDependenciesWithoutConsumingPreviewAndCommitsOnlySelectedContent() throws Exception {
        Long id = createCourse();
        var file = sampleFile();
        var p = imports.preview(teacherAuth,id,file);
        assertThat(p.graphVersion()).isZero();
        assertThat(p.draft().edges()).hasSize(3);
        var both = List.of("A","B");
        for (var invalid : List.of(
                new GraphSelection(List.of(), List.of()),
                new GraphSelection(List.of("B"), List.of()),
                new GraphSelection(both, List.of(0)),
                new GraphSelection(both, List.of(1,2)),
                new GraphSelection(both, List.of(2,3)),
                new GraphSelection(both, List.of(2,2)),
                new GraphSelection(List.of("A","A"), List.of()),
                new GraphSelection(List.of("X"), List.of()))) {
            assertThatThrownBy(() -> imports.confirmSelected(teacherAuth,id,p.id(),invalid)).isInstanceOf(BusinessException.class);
        }
        assertThat(revisions.current(id)).isZero();
        MockMvcBuilders.standaloneSetup(controller).build().perform(
                post("/api/ai/knowledge-graph-draft/{id}/confirm-selection", p.id())
                        .header("Authorization", teacherAuth).param("courseId", id.toString()).contentType("application/json")
                        .content("{\"nodeCodes\":[\"B\",\"A\"],\"edgeIndexes\":[2]}"))
                .andExpect(jsonPath("$.code").value(200));
        verify(chat,times(1)).generateKnowledgeGraphDraft(contains("Python merge sort"));
        assertThat(nodes.findByCourseIdAndDeletedFalse(id)).extracting(n -> n.getSourceQuote())
                .containsExactlyInAnyOrder("Python","merge");
        assertThat(edges.inCourse(id)).singleElement().satisfies(e -> assertThat(e.getRelationType()).isEqualTo("CONTAINS"));
        assertThat(revisions.current(id)).isOne();
        var noChange = new GraphSelection(both,List.of(2));
        assertThatThrownBy(() -> imports.confirmSelected(teacherAuth,id,p.id(),noChange)).hasMessageContaining("失效");

        var next = imports.preview(teacherAuth,id,file);
        var stale = imports.preview(teacherAuth,id,file);
        assertThat(next.existingEdgeIndexes()).containsExactly(2);
        assertThatThrownBy(() -> imports.confirmSelected(teacherAuth,id,next.id(),noChange)).hasMessageContaining("均已存在");
        assertThat(revisions.current(id)).isOne();
        imports.confirmSelected(teacherAuth,id,next.id(),new GraphSelection(both,List.of(0,2)));
        assertThat(edges.inCourse(id)).hasSize(2);
        assertThat(nodes.findByCourseIdAndDeletedFalse(id)).hasSize(2);
        assertThatThrownBy(() -> imports.confirmSelected(teacherAuth,id,stale.id(),new GraphSelection(List.of("C"),List.of())))
                .hasMessageContaining("图谱已更新");
        assertThat(revisions.current(id)).isEqualTo(2L);
    }
}
