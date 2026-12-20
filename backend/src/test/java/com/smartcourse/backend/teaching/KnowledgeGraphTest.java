package com.smartcourse.backend.teaching;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.dto.TeachingRequests.*;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.knowledge.GraphRemovals;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.AiChatService;
import com.smartcourse.backend.teaching.service.GraphImportService;
import com.smartcourse.backend.teaching.service.KnowledgeGraphService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:graph;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class KnowledgeGraphTest {
    @Autowired MockMvc mvc;
    @Autowired KnowledgeGraphService graph;
    @Autowired GraphCommands commands;
    @Autowired GraphRemovals removals;
    @Autowired GraphRevisions revisions;
    @Autowired TeachingClassRepository classes;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired KnowledgeEdgeRepository edges;
    @Autowired GraphImportService imports;
    @MockitoBean AiChatService chat;
    @Autowired UserRepository users;
    private Long teacherId;
    private String owner;
    private static final String AI = """
        {"nodes":[{"name":"键","code":"K1","sourceIndex":1,"quote":"键"},
                  {"name":"内连接","code":"K2","parentCode":"K1","sourceIndex":1,"quote":"内连接"},
                  {"name":"左连接","code":"K3","sourceIndex":1,"quote":"左连接"}],
         "edges":[{"sourceCode":"K2","targetCode":"K3","relationType":"RELATED"}]}
        """;
    private final MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain",
            "按键执行内连接或左连接".getBytes(StandardCharsets.UTF_8));
    private Long course;

    private Long course() {
        var record = new TeachingClass();
        record.setTeacherId(teacherId);
        record.setClassName(UUID.randomUUID().toString());
        record.setCourseInfoJson("{\"catalogNodes\":[{\"id\":42,\"title\":\"数据合并\",\"nodeType\":\"章\"}]}");
        record.setSemester("秋季");
        record.setStatus("OPEN");
        return classes.saveAndFlush(record).getId();
    }

    @BeforeEach
    void setUp() {
        teacherId = TeacherFixture.registered(users).getId();
        owner = "Bearer user-" + teacherId;
        course = course();
    }

    private Long create(String name, Long parent) {
        return graph.createNode(owner, new CreateKnowledgeNodeRequest(course, null, name, name,
                null, "基础", 50, parent)).getId();
    }

    private KnowledgeNode read(Long id) { return nodes.findById(id).orElseThrow(); }

    private KnowledgeEdge connect(Long a, Long b, String type) {
        return graph.createEdge(owner, new CreateKnowledgeEdgeRequest(a, b, type, BigDecimal.ONE));
    }

    @Test
    void legacyAndVersionedEditsShareTheLockRevisionAndRestorableHierarchy() {
        Long a = create("A", null), b = create("B", a), c = create("C", b);
        long current = revisions.current(course);
        assertThat(current).isEqualTo(3L);
        var structural = edges.inCourse(course).stream().filter(e -> e.getTargetNodeId().equals(b))
                .findFirst().orElseThrow();
        graph.deleteEdge(owner, structural.getId());
        assertThat(read(b).getParentId()).isNull();
        assertThat(read(c).getLevel()).isEqualTo(2);
        assertThatThrownBy(() -> commands.createEdge(owner, new CreateKnowledgeEdgeRequest(
                a, b, "APPLIES_TO", BigDecimal.ONE), current)).hasMessageContaining("图谱已更新");
        var page = removals.page(owner, course, null);
        assertThat(page.graphVersion()).isEqualTo(current + 1);
        removals.restore(owner, course, page.items().get(0).id(), current + 1);
        assertThat(read(b).getParentId()).isEqualTo(a);
        assertThat(read(c).getLevel()).isEqualTo(3);
        var edge = commands.createEdge(owner, new CreateKnowledgeEdgeRequest(
                a, b, "APPLIES_TO", BigDecimal.ONE), current + 2);
        commands.updateEdge(owner, edge.getId(), new UpdateKnowledgeEdgeRequest(
                "EXPLAINS", null, null, c), current + 3);
        var actual = edges.findById(edge.getId()).orElseThrow();
        assertThat(actual.getTargetNodeId()).isEqualTo(c);
        assertThat(actual.getRelationType()).isEqualTo("EXPLAINS");
        assertThat(revisions.current(course)).isEqualTo(current + 4);
    }

    @Test
    void omittedAppendOnlyAllowsNodeOnlyConfirmationOnAnEmptyGraph() {
        when(chat.generateKnowledgeGraphDraft(anyString())).thenReturn(AI, AI.replace("\"parentCode\":\"K1\",", ""));
        var initial = imports.preview(owner, course, file);
        imports.confirm(owner, course, initial.id(), List.of("K2"));
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).singleElement().satisfies(n -> {
            assertThat(n.getNodeCode()).isEqualTo("K2");
            assertThat(n.getParentId()).isNull();
        });
        var reuse = imports.preview(owner, course, file);
        assertThatThrownBy(() -> imports.confirm(owner, course, reuse.id(), List.of("K3")))
                .hasMessageContaining("明确选择追加");
        assertThat(revisions.current(course)).isOne();
    }

    @Test
    void modelPreviewSupportsApplicationAndExplanationAcrossBothConfirmationPaths() {
        when(chat.generateKnowledgeGraphDraft(anyString())).thenReturn(
                AI.replace("RELATED", "APPLIES_TO"), AI.replace("RELATED", "EXPLAINS"));
        var first = imports.preview(owner, course, file, true);
        imports.confirm(owner, course, first.id(), List.of("K2", "K3"));
        assertThat(edges.inCourse(course)).extracting(KnowledgeEdge::getRelationType).containsExactly("APPLIES_TO");
        var other = course();
        var second = imports.preview(owner, other, file);
        imports.confirmSelected(owner, other, second.id(), new com.smartcourse.backend.teaching.dto.GraphSelection(
                List.of("K1", "K2", "K3"), List.of(0, 1)));
        assertThat(edges.inCourse(other)).extracting(KnowledgeEdge::getRelationType)
                .containsExactlyInAnyOrder("EXPLAINS", "CONTAINS");
        assertThat(revisions.current(course)).isOne();
        assertThat(revisions.current(other)).isOne();
    }

    @Test
    void writesHierarchyAtomicallyAndRepairsLevelsAfterDetach() {
        var a = create("A", null);
        var b = create("B", a);
        var c = create("C", b);
        assertThat(read(c).getLevel()).isEqualTo(3);
        var ab = connect(a, b, "CONTAINS");
        assertThat(edges.activeInCourse(course)).hasSize(2);
        assertThatThrownBy(() -> graph.deleteNode(owner, a)).hasMessageContaining("子知识点");
        assertThatThrownBy(() -> graph.updateNode(owner, a, new UpdateKnowledgeNodeRequest(
                null, null, "错误", null, null, null, null, c))).hasMessageContaining("循环");
        assertThat(read(a).getNodeName()).isEqualTo("A");
        assertThatThrownBy(() -> graph.updateEdge(owner, ab.getId(),
                new UpdateKnowledgeEdgeRequest(null, null, c, null))).hasMessageContaining("循环");
        assertThat(read(b).getParentId()).isEqualTo(a);
        graph.deleteEdge(owner, ab.getId());
        assertThat(read(b).getParentId()).isNull();
        assertThat(read(b).getLevel()).isEqualTo(1);
        assertThat(read(c).getLevel()).isEqualTo(2);
        assertThatThrownBy(() -> graph.deleteEdge(owner, ab.getId())).hasMessageContaining("已删除");
        graph.updateNode(owner, c, new UpdateKnowledgeNodeRequest(null, null, null, null, null, null, null, a));
        assertThat(edges.activeInCourse(course)).singleElement().satisfies(e -> {
            assertThat(e.getSourceNodeId()).isEqualTo(a);
            assertThat(e.getTargetNodeId()).isEqualTo(c);
        });
    }

    @Test
    void relationEditsValidateEndpointsIdentityDirectionAndType() {
        var a = create("A", null);
        var b = create("B", null);
        var c = create("C", null);
        var foreign = graph.createNode(owner, new CreateKnowledgeNodeRequest(
                course(), null, "A", "A", null, null, null, null)).getId();
        var ab = connect(a, b, "PREREQUISITE");
        connect(b, c, "PRECEDES");
        assertThatThrownBy(() -> connect(a, foreign, "RELATED")).hasMessageContaining("同一课程");
        assertThatThrownBy(() -> connect(a, a, "RELATED")).hasMessageContaining("自身");
        assertThatThrownBy(() -> connect(a, c, "CUSTOM")).hasMessageContaining("类型");
        assertThatThrownBy(() -> connect(c, a, "PREREQUISITE")).hasMessageContaining("循环");
        var ca = connect(c, a, "RELATED");
        assertThatThrownBy(() -> connect(a, c, "RELATED")).hasMessageContaining("已存在");
        assertThatThrownBy(() -> graph.updateEdge(owner, ca.getId(), new UpdateKnowledgeEdgeRequest("PREREQUISITE", null)))
                .hasMessageContaining("循环");
        assertThatThrownBy(() -> graph.updateEdge(owner, ab.getId(), new UpdateKnowledgeEdgeRequest(null, null, a, foreign)))
                .hasMessageContaining("同一课程");
        String stranger = "Bearer user-" + TeacherFixture.registered(users).getId();
        assertThatThrownBy(() -> graph.deleteEdge(stranger, ab.getId())).hasMessageContaining("无权");
        graph.updateEdge(owner, ab.getId(), new UpdateKnowledgeEdgeRequest("CONTAINS", null, b, a));
        assertThat(read(a).getParentId()).isEqualTo(b);
        graph.updateEdge(owner, ab.getId(), new UpdateKnowledgeEdgeRequest("RELATED", null));
        assertThat(read(a).getParentId()).isNull();
        graph.deleteNode(owner, a);
        assertThat(edges.activeInCourse(course)).hasSize(1);
        assertThat(edges.findById(ca.getId()).orElseThrow().getDeleted()).isTrue();
    }

    @Test
    void identityAndCatalogChecksApplyAcrossEntryPoints() {
        var a = create("A", null);
        assertThatThrownBy(() -> create(" A ", null)).hasMessageContaining("同名");
        assertThatThrownBy(() -> create(" ", null)).hasMessageContaining("名称");
        assertThatThrownBy(() -> graph.createNode(owner, new CreateKnowledgeNodeRequest(
                course, null, "other", "A", null, null, null, null))).hasMessageContaining("编码");
        assertThatThrownBy(() -> graph.updateNode(owner, a, new UpdateKnowledgeNodeRequest(
                null, 10L, null, null, null, null, null, null))).hasMessageContaining("章节");
        graph.updateNode(owner, a, new UpdateKnowledgeNodeRequest(null, 42L, null, "", null, null, null, null));
        assertThat(read(a).getNodeCode()).isNull();
        assertThatThrownBy(() -> graph.deleteNode(owner, a)).hasMessageContaining("目录");
        graph.updateNode(owner, a, new UpdateKnowledgeNodeRequest(null, 0L, null, null, null, null, null, null));
        graph.deleteNode(owner, a);
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).isEmpty();
    }

    @Test
    void previewReservesCodesKeepsEvidenceAndDoesNotOverwriteExistingNodes() {
        Long k1 = create("K1", null);
        create("左连接", null);
        when(chat.generateKnowledgeGraphDraft(anyString())).thenReturn(AI);
        var preview = imports.preview(owner, course, file, true);
        assertThat(preview.conflicts()).extracting(GraphImportService.Conflict::code).containsExactly("K3");
        assertThat(preview.draft().nodes().get(1).parentCode()).isEqualTo("K1-2");
        assertThat(preview.draft().edges()).hasSize(2);
        assertThatThrownBy(() -> imports.confirm(owner, course, preview.id())).hasMessageContaining("冲突");
        for (var invalid : List.of(List.<String>of(), List.of("BAD"), List.of("K2", "K2"))) {
            assertThatThrownBy(() -> imports.confirm(owner, course, preview.id(), invalid)).hasMessageContaining("请选择");
        }
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(2);
        imports.confirm(owner, course, preview.id(), List.of("K1-2", "K2"));
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(4);
        assertThat(read(k1).getNodeName()).isEqualTo("K1");
        assertThat(edges.activeInCourse(course)).singleElement().satisfies(e -> {
            var child = read(e.getTargetNodeId());
            assertThat(child.getSourceQuote()).isEqualTo("内连接");
            assertThat(child.getLevel()).isEqualTo(2);
            assertThat(child.getParentId()).isEqualTo(e.getSourceNodeId());
            assertThat(read(e.getSourceNodeId()).getNodeCode()).isEqualTo("K1-2");
        });
        assertThatThrownBy(() -> imports.confirm(owner, course, preview.id())).hasMessageContaining("失效");
    }

    @Test
    void stalePreviewRejectsConflictAndSelectedChildCanStandAlone() {
        when(chat.generateKnowledgeGraphDraft(anyString())).thenReturn(AI);
        var preview = imports.preview(owner, course, file, true);
        create("键", null);
        assertThatThrownBy(() -> imports.confirm(owner, course, preview.id())).hasMessageContaining("冲突");
        imports.confirm(owner, course, preview.id(), List.of("K2"));
        assertThat(edges.activeInCourse(course)).isEmpty();
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).filteredOn(n -> n.getNodeName().equals("内连接"))
                .singleElement().satisfies(n -> {
                    assertThat(n.getParentId()).isNull();
                    assertThat(n.getLevel()).isEqualTo(1);
                });
    }

    @Test
    void modelCannotIntroduceInconsistentParentsOrDuplicateRelations() {
        String conflict = AI.replace("\"relationType\":\"RELATED\"", "\"relationType\":\"CONTAINS\"")
                .replace("\"sourceCode\":\"K2\",\"targetCode\":\"K3\"", "\"sourceCode\":\"K3\",\"targetCode\":\"K2\"");
        String duplicate = AI.replace("\"edges\":[", "\"edges\":[{\"sourceCode\":\"K3\",\"targetCode\":\"K2\",\"relationType\":\"RELATED\"},");
        when(chat.generateKnowledgeGraphDraft(anyString())).thenReturn(conflict, duplicate);
        assertThatThrownBy(() -> imports.preview(owner, course, file)).hasMessageContaining("冲突");
        assertThatThrownBy(() -> imports.preview(owner, course, file)).hasMessageContaining("已存在");
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).isEmpty();
    }

    @Test
    void httpClientCanAppendSelectedCandidatesAndEditAnEdgeWithoutLosingItsId() throws Exception {
        var first = create("K1", null);
        when(chat.generateKnowledgeGraphDraft(anyString())).thenReturn(AI);
        var response = mvc.perform(multipart("/api/ai/knowledge-graph-draft")
                        .file(file).param("courseId", course.toString()).param("append", "true").header("Authorization", owner))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.draft.nodes[0].code").value("K1-2"))
                .andReturn().getResponse().getContentAsByteArray();
        String preview = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response).at("/data/id").asText();
        mvc.perform(post("/api/ai/knowledge-graph-draft/{id}/confirm", preview)
                        .param("courseId", course.toString()).header("Authorization", owner)
                        .contentType("application/json").content("{\"nodeCodes\":[\"K2\",\"K3\"]}"))
                .andExpect(jsonPath("$.code").value(200));
        var relation = edges.activeInCourse(course).get(0);
        mvc.perform(put("/api/knowledge/edges/{id}", relation.getId()).header("Authorization", owner)
                        .contentType("application/json")
                        .content("{\"sourceNodeId\":" + first + ",\"relationType\":\"PREREQUISITE\"}"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.sourceNodeId").value(first.intValue()))
                .andExpect(jsonPath("$.data.id").value(relation.getId().intValue()));
        assertThat(edges.findById(relation.getId()).orElseThrow().getRelationType()).isEqualTo("PREREQUISITE");
    }

    @Test
    void racingEditsCannotCreateOppositePrerequisites() throws Exception {
        var a = create("A", null);
        var b = create("B", null);
        var start = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> ab = pool.submit(() -> race(start, a, b));
            Future<Boolean> ba = pool.submit(() -> race(start, b, a));
            assertThat(List.of(ab.get(10, TimeUnit.SECONDS), ba.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(edges.activeInCourse(course)).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean race(CyclicBarrier start, Long source, Long target) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            connect(source, target, "PREREQUISITE");
            return true;
        } catch (BusinessException ex) {
            assertThat(ex).hasMessageContaining("循环");
            return false;
        }
    }
}
