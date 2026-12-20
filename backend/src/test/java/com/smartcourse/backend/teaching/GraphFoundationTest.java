package com.smartcourse.backend.teaching;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.ClassController;
import com.smartcourse.backend.teaching.controller.KnowledgeController;
import com.smartcourse.backend.teaching.controller.KnowledgeReferenceController;
import com.smartcourse.backend.teaching.dto.KnowledgeReferenceRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.*;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.knowledge.GraphQueries;
import com.smartcourse.backend.teaching.reference.ReferenceService;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.controller.EditionController;
import com.smartcourse.backend.teaching.material.MaterialAccess;
import com.smartcourse.backend.teaching.material.EditionService;
import com.smartcourse.backend.teaching.studio.StudioService;
import com.smartcourse.backend.teaching.dto.StudioRequests.*;
import com.smartcourse.backend.teaching.dto.EditionRequests.Check;
import org.springframework.mock.web.MockMultipartFile;
import java.util.Map;
import java.util.Set;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:graph_foundation;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/teaching-test-uploads",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class GraphFoundationTest extends RegisteredTeacherTest {
    @Autowired com.smartcourse.backend.teaching.knowledge.PythonMap template;
    @Autowired TeachingClassRepository classes;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired GraphQueries queries;
    @Autowired GraphCommands commands;
    @Autowired ReferenceService references;
    @Autowired ClassController controller;
    @Autowired KnowledgeController knowledge;
    @Autowired KnowledgeReferenceController referenceController;
    @Autowired org.springframework.transaction.support.TransactionTemplate transaction;

    @Autowired EditionController editions;
    @Autowired StudioService studio;
    @Autowired MaterialAccess materialAccess;

    private EditionService.Detail upload(Long course, Long previous, Long audience, String text) {
        var file = new MockMultipartFile("file", "a.txt", "text/plain", text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return editions.upload(teacherAuth,course,"匿名教材","DOC",previous,null,List.of(audience),null,
                null,true,true,false,file,null).getData();
    }

    private Design design(Long revision, Long graphVersion, List<Long> nodes, List<Long> files) {
        return new Design(revision, graphVersion, nodes, files, "HOMEWORK","告警核对","解释原因","比较来源",
                "独立复测","2026-12-01T08:00:00","2026-12-02T08:00:00","为什么不能只比较行数？");
    }

    @Test
    void templatePreviewDoesNotWriteAndCannotOverwriteARealGraph() {
        Long id=course();
        var group=classes.findById(id).orElseThrow();
        group.setCourseInfoJson("{\"courseName\":\"Python编程与数据分析基础\"}");
        classes.saveAndFlush(group);
        rejects(403,()->template.preview("Bearer user-" + anotherTeacher(),id));
        assertThat((List<?>)template.preview(teacherAuth,id).get("nodes")).hasSize(12);
        assertThat((List<?>)queries.graph(teacherAuth,id).get("nodes")).isEmpty();
        template.initialize(teacherAuth,id,0L);
        var result = queries.graph(teacherAuth,id);
        assertThat(result.get("graphVersion")).isEqualTo(1L);
        assertThat((List<?>)result.get("nodes")).hasSize(12);
        assertThat((List<?>)result.get("edges")).hasSize(16);
        rejects(409,()->template.initialize(teacherAuth,id,0L));
        rejects(409,()->template.initialize(teacherAuth,id,1L));
        assertThat(queries.graph(teacherAuth,id).get("graphVersion")).isEqualTo(1L);
    }

    @Test
    void chapterSelectionUsesStoredIdsAndRejectsStaleEdits() {
        Long a = course();
        var row = classes.findById(a).orElseThrow();
        row.setCourseInfoJson("{\"courseName\":\"示范课程\",\"catalogNodes\":[{\"id\":15,\"title\":\"合并\"}]}");
        classes.saveAndFlush(row);
        rejects(409,()->commands.createNode(teacherAuth,new CreateKnowledgeNodeRequest(a,1L,"数据框","C",null,"基础",null,null),0L));
        var node = commands.createNode(teacherAuth,new CreateKnowledgeNodeRequest(a,15L,"数据框","C",null,"基础",null,null),0L);
        assertThat(node.getCatalogNodeId()).isEqualTo(15L);
        rejects(401,()->controller.listStudents(null,a,1,10));
        rejects(404,()->controller.listStudents("Bearer user-" + anotherTeacher(),a,1,10));
        controller.archiveClass(teacherAuth,a);
        rejects(403,()->controller.removeStudent(teacherAuth,a,9L));
        rejects(409,()->commands.createNode(teacherAuth,node(a,"Z",null),1L));
    }

    @Test
    void classroomEditsAreVersionedAndMemoryIsOptInPerTeacherAndClass() {
        String title=UUID.randomUUID().toString();
        Long a=addClass(title,teacherId), b=addClass(title,teacherId);
        assertThat(studio.load(teacherAuth,a,b).mode()).isEqualTo("OFF");
        var edited=studio.save(teacherAuth,a,b,new Save(0L, Map.of("rounds",List.of(Map.of("total",40,"correct",5,"unsure",0,"wrong",0,"extra",0,"task","演示","topic","连接","question","结果几行","action","继续等待","date","2026-12-19")))));
        assertThat(edited.revision()).isPositive();
        assertThat(studio.load(teacherAuth,a,a).content()).isEmpty();
        rejects(403,()->studio.load("Bearer user-" + anotherTeacher(),a,b));
        rejects(409,()->studio.save(teacherAuth,a,b,new Save(0L,Map.of())));
        rejects(400,()->studio.save(teacherAuth,a,b,new Save(edited.revision(),Map.of("chat","x"))));
        var shortTerm=studio.remember(teacherAuth,a,b,new Memory(edited.revision(),"SHORT","先解释"));
        assertThat(shortTerm.expiresAt()).isAfter(java.time.Instant.now());
        var keep=studio.remember(teacherAuth,a,b,new Memory(shortTerm.revision(),"LONG","先预测"));
        assertThat(keep.expiresAt()).isNull();
        assertThat(studio.load(teacherAuth,a,a).preference()).isEmpty();
        var off=studio.remember(teacherAuth,a,b,new Memory(keep.revision(),"OFF",""));
        assertThat(off.preference()).isEmpty();
        assertThat(off.content()).containsKey("rounds");
        controller.archiveClass(teacherAuth,b);
        rejects(409,()->studio.save(teacherAuth,a,b,new Save(off.revision(),Map.of())));
    }

    @Test
    void editionAndHandoffPreserveEvidenceAndEnforceClassVisibility() {
        String title=UUID.randomUUID().toString();
        Long a=addClass(title,teacherId), b=addClass(title,teacherId);
        var ids=List.of(commands.createNode(teacherAuth,node(a,"多键连接",null),0L).getId());
        rejects(403,()->upload(a,null,course(),"该资料不可见"));
        var old=upload(a,null,b,"data.merge(other) 用于表的匹配。");
        assertThat(old.hits()).singleElement().satisfies(h->assertThat(h.term()).isEqualTo("merge("));
        assertThat(materialAccess.overrides(Set.of(a))).containsEntry(old.id(),false);
        assertThat(materialAccess.overrides(Set.of(b))).containsEntry(old.id(),true);
        var selection=new Check(old.version(),List.of(0),"演示");
        var confirmed=editions.confirm(teacherAuth,a,old.id(),selection).getData();
        assertThat(confirmed.confirmed()).hasSize(1);
        rejects(409,()->editions.confirm(teacherAuth,a,old.id(),selection));
        rejects(403,()->editions.get("Bearer user-" + anotherTeacher(),a,old.id()));
        var initial=design(0L,1L,ids,List.of(old.id()));
        rejects(403,()->studio.handoff(teacherAuth,a,a,initial));
        rejects(400,()->studio.handoff(teacherAuth,a,b,design(0L,1L,List.of(),List.of())));
        rejects(409,()->studio.handoff(teacherAuth,a,b,design(0L,0L,ids,List.of())));
        rejects(409,()->studio.handoff(teacherAuth,a,b,initial));
        var fields=new com.fasterxml.jackson.databind.ObjectMapper().convertValue(initial,Map.class);
        fields.remove("revision");
        var revision=studio.save(teacherAuth,a,b,new Save(0L,Map.of("draft",fields))).revision();
        var design=design(revision,1L,ids,List.of(old.id()));
        var sent=studio.handoff(teacherAuth,a,b,design);
        assertThat(sent.resources().get(0).evidence()).isEqualTo(confirmed.confirmed());
        assertThat(studio.handoff(teacherAuth,a,b,design).referenceId()).isEqualTo(sent.referenceId());
        var next=upload(a,old.id(),b,"新加的前言\n\ndata.merge(other) 用于表的匹配。");
        assertThat(next.revision()).isEqualTo(2);
        assertThat(next.changes()).hasSize(1);
        assertThat(next.confirmed()).isEmpty();
        assertThat(editions.get(teacherAuth,a,old.id()).getData().confirmed()).hasSize(1);
        rejects(409,()->studio.handoff(teacherAuth,a,b,design));
        assertThat(references.history(teacherAuth,a,null)).hasSize(1);
    }

    private Long addClass(String name, Long teacherId) {
        TeachingClass row = new TeachingClass();
        row.setTeacherId(teacherId);
        row.setClassName("教学班");
        row.setCourseInfoJson("{\"courseName\":\"" + name + "\"}");
        row.setStatus("OPEN");
        row.setSemester("秋");
        return classes.saveAndFlush(row).getId();
    }

    private Long course() { return addClass(UUID.randomUUID().toString(), teacherId); }

    private CreateKnowledgeNodeRequest node(Long course, String code, Long parent) {
        return new CreateKnowledgeNodeRequest(course, null, code, code, null, "基础", null, parent);
    }

    private long version(Long course) { return (long) queries.graph(teacherAuth, course).get("graphVersion"); }

    private void rejects(int code, org.assertj.core.api.ThrowableAssert.ThrowingCallable work) {
        assertThatThrownBy(work).isInstanceOfSatisfying(BusinessException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(code));
    }

    @Test
    void onlyConfirmedNodesOfThisCourseAndOpenClassesCanBeUsed() {
        Long a = course(), b = course(), other = addClass("外班", anotherTeacher());
        Long id = commands.createNode(teacherAuth, node(a, "A", null), 0L).getId();
        Long outside = commands.createNode(teacherAuth, node(b, "B", null), 0L).getId();
        var valid = new KnowledgeReferenceRequest(a, a, 1L, List.of(id));
        rejects(401, () -> references.confirm(null, valid));
        rejects(403, () -> references.confirm("Bearer user-" + anotherTeacher(), valid));
        rejects(403, () -> references.confirm(teacherAuth, new KnowledgeReferenceRequest(a, b, 1L, List.of(id))));
        rejects(403, () -> references.confirm(teacherAuth, new KnowledgeReferenceRequest(a, other, 1L, List.of(id))));
        rejects(400, () -> references.confirm(teacherAuth, new KnowledgeReferenceRequest(a, a, 1L, List.of())));
        rejects(400, () -> references.validate(teacherAuth, new KnowledgeReferenceRequest(a, a, null, List.of(id))));
        rejects(422, () -> references.confirm(teacherAuth, new KnowledgeReferenceRequest(a, a, 1L, List.of(id, outside))));
        rejects(409, () -> controller.deleteClass(teacherAuth, b));
        var pending = nodes.findById(id).orElseThrow();
        pending.setStatus("PENDING");
        nodes.saveAndFlush(pending);
        rejects(422, () -> references.confirm(teacherAuth, valid));
        controller.archiveClass(teacherAuth, a);
        rejects(409, () -> references.confirm(teacherAuth, valid));
        assertThat(references.history(teacherAuth, a, null)).isEmpty();
    }

    @Test
    void secondClassUsesFirstGraphAndPreservesEvidenceAfterDeletion() {
        String title = UUID.randomUUID().toString();
        Long first = addClass(title, teacherId), second = addClass(title, teacherId);
        rejects(403, () -> queries.graph(teacherAuth, second));
        rejects(403, () -> commands.createNode(teacherAuth, node(second, "X", null), 0L));
        var original = commands.createNode(teacherAuth, node(first, "merge", null), 0L);
        var request = new KnowledgeReferenceRequest(first, second, 1L, List.of(original.getId(), original.getId()));
        assertThat(references.validate(teacherAuth, request).nodes()).hasSize(1);
        assertThat(references.history(teacherAuth, first, null)).isEmpty();
        var saved = references.confirm(teacherAuth, request);
        assertThat(references.history(teacherAuth, first, saved.id())).isEmpty();
        rejects(403, () -> references.get("Bearer user-" + anotherTeacher(), first, saved.id()));
        rejects(404, () -> references.get(teacherAuth, course(), saved.id()));
        commands.deleteNode(teacherAuth, original.getId(), 1L);
        rejects(409, () -> references.confirm(teacherAuth, request));
        rejects(422, () -> references.validate(teacherAuth, new KnowledgeReferenceRequest(first, second, 2L, request.knowledgeNodeIds())));
        assertThat(references.get(teacherAuth, first, saved.id()).selection()).isEqualTo(saved.selection());
        assertThat(references.history(teacherAuth, first, null)).hasSize(1);
    }

    @Test
    void reparentingShiftsTheWholeBranchOnceAndRejectsItsOwnDescendants() {
        Long course = course();
        Long p = commands.createNode(teacherAuth, node(course, "P", null), 0L).getId();
        Long root = commands.createNode(teacherAuth, node(course, "root", null), 1L).getId();
        Long child = commands.createNode(teacherAuth, node(course, "child", root), 2L).getId();
        Long leaf = commands.createNode(teacherAuth, node(course, "leaf", child), 3L).getId();
        Long independent = commands.createNode(teacherAuth, node(course, "concept", null), 4L).getId();
        commands.createEdge(teacherAuth, new CreateKnowledgeEdgeRequest(root, independent, "CONTAINS", BigDecimal.ONE), 5L);
        var move = new UpdateKnowledgeNodeRequest(null, null, null, null, null, null, null, p);
        commands.updateNode(teacherAuth, root, move, 6L);
        assertThat(version(course)).isEqualTo(7);
        assertThat(nodes.findById(leaf).orElseThrow().getLevel()).isEqualTo(3);
        assertThat(nodes.findById(independent).orElseThrow().getLevel()).isZero();
        var invalid = new UpdateKnowledgeNodeRequest(null, null, null, null, null, null, null, leaf);
        rejects(422, () -> commands.updateNode(teacherAuth, root, invalid, 7L));
        assertThat(version(course)).isEqualTo(7);
        assertThat(nodes.findById(root).orElseThrow().getParentId()).isEqualTo(p);
        var detach = new UpdateKnowledgeNodeRequest(null, null, null, null, null, null, null, 0L);
        commands.updateNode(teacherAuth, root, detach, 7L);
        assertThat(nodes.findById(leaf).orElseThrow().getLevel()).isEqualTo(2);
        assertThat((List<?>) queries.graph(teacherAuth, course).get("edges")).hasSize(3);
    }

    @Test
    void detachingAnExistingParentKeepsTheChildAndItsIndependentLinks() {
        Long course=course();
        Long p=commands.createNode(teacherAuth,node(course,"P",null),0L).getId();
        Long c=commands.createNode(teacherAuth,node(course,"C",p),1L).getId();
        commands.createEdge(teacherAuth,new CreateKnowledgeEdgeRequest(p,c,"RELATED",BigDecimal.ONE),2L);
        var result=commands.updateNode(teacherAuth,c,new UpdateKnowledgeNodeRequest(null,null,null,null,null,null,0,0L),3L);
        assertThat(result.getParentId()).isNull();
        assertThat((List<?>)queries.graph(teacherAuth,course).get("edges")).hasSize(1);
        commands.deleteNode(teacherAuth,p,4L);
        assertThat(nodes.findById(c).orElseThrow().getDeleted()).isFalse();
    }

    @Test
    void parentAndEdgeAreAtomicAndFailuresDoNotAdvanceTheVersion() {
        Long course = course();
        Long parent = commands.createNode(teacherAuth, node(course, "P", null), 0L).getId();
        Long child = commands.createNode(teacherAuth, node(course, "C", parent), 1L).getId();
        assertThat((List<?>) queries.graph(teacherAuth, course).get("edges")).hasSize(1);
        rejects(409, () -> commands.deleteNode(teacherAuth, parent, 2L));
        rejects(409, () -> commands.createNode(teacherAuth, node(course, " C ", null), 2L));
        var edge = commands.createEdge(teacherAuth, new CreateKnowledgeEdgeRequest(parent, child, "PREREQUISITE", BigDecimal.ONE), 2L);
        rejects(422, () -> commands.createEdge(teacherAuth, new CreateKnowledgeEdgeRequest(child, parent, "PRECEDES", null), 3L));
        rejects(409, () -> commands.createEdge(teacherAuth, new CreateKnowledgeEdgeRequest(parent, child, "PRECEDES", null), 3L));
        assertThat(version(course)).isEqualTo(3);
        commands.deleteNode(teacherAuth, child, 3L);
        assertThat((List<?>) queries.graph(teacherAuth, course).get("edges")).isEmpty();
        rejects(404, () -> commands.deleteEdge(teacherAuth, edge.getId(), 4L));
        assertThat(version(course)).isEqualTo(4);
    }

    @Test
    void graphVersionReturnsOnlyTheCommittedRevisionForThisCourseWithoutCaching() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(knowledge).build();
        String route = "/api/knowledge/v1/graph-version";
        Long id = course(), other = course();
        mvc.perform(get(route).param("courseId", id.toString()).header("Authorization", teacherAuth))
                .andExpect(header().string("Cache-Control", "no-store, private"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data.courseId").value(id.intValue()))
                .andExpect(jsonPath("$.data.graphVersion").value(0));

        Long a = commands.createNode(teacherAuth, node(id, "A", null), 0L).getId();
        Long b = commands.createNode(teacherAuth, node(id, "B", null), 1L).getId();
        commands.createEdge(teacherAuth, new CreateKnowledgeEdgeRequest(a, b, "PREREQUISITE", BigDecimal.ONE), 2L);
        rejects(409, () -> commands.deleteNode(teacherAuth, a, 2L));
        mvc.perform(get(route).param("courseId", id.toString()).header("Authorization", teacherAuth))
                .andExpect(header().string("Cache-Control", "no-store, private"))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data.courseId").value(id.intValue()))
                .andExpect(jsonPath("$.data.graphVersion").value(3));
        assertThat(version(id)).isEqualTo(3);
        mvc.perform(get(route).param("courseId", other.toString()).header("Authorization", teacherAuth))
                .andExpect(jsonPath("$.data.courseId").value(other.intValue()))
                .andExpect(jsonPath("$.data.graphVersion").value(0));
    }

    @Test
    void graphVersionRejectsAnonymousForeignAndNonAnchorAccessLikeTheFullGraph() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(knowledge)
                .setControllerAdvice(new com.smartcourse.backend.common.GlobalExceptionHandler()).build();
        String name = UUID.randomUUID().toString();
        Long id = addClass(name, teacherId), room = addClass(name, teacherId);
        String route = "/api/knowledge/v1/graph-version";
        for (String path : List.of(route, "/api/knowledge/graph")) {
            mvc.perform(get(path).param("courseId", id.toString()))
                    .andExpect(jsonPath("$.code").value(401))
                    .andExpect(jsonPath("$.data").doesNotExist());
            mvc.perform(get(path).param("courseId", id.toString()).header("Authorization", "Bearer user-" + anotherTeacher()))
                    .andExpect(jsonPath("$.code").value(403))
                    .andExpect(jsonPath("$.data").doesNotExist());
            mvc.perform(get(path).param("courseId", room.toString()).header("Authorization", teacherAuth))
                    .andExpect(jsonPath("$.code").value(403))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
        mvc.perform(get(route).header("Authorization", teacherAuth))
                .andExpect(header().string("Cache-Control", "no-store, private"))
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void teacherHttpContractSupportsReviewConfirmationAndOldEvidence() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(knowledge, referenceController)
                .setControllerAdvice(new com.smartcourse.backend.common.GlobalExceptionHandler()).build();
        Long course = course();
        String root = "/api/knowledge/v1/references";
        Long node = commands.createNode(teacherAuth, node(course, "merge", null), 0L).getId();
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        String payload = json.writeValueAsString(new KnowledgeReferenceRequest(course, course, 1L, List.of(node)));
        mvc.perform(get("/api/knowledge/graph").param("courseId", course.toString()).header("Authorization", teacherAuth))
                .andExpect(jsonPath("$.data.graphVersion").value(1))
                .andExpect(jsonPath("$.data.nodes[0].nodeName").value("merge"));
        mvc.perform(post(root + "/validate").header("Authorization", teacherAuth).contentType("application/json").content(payload))
                .andExpect(jsonPath("$.data.nodes[0].nodeName").value("merge"));
        byte[] saved = mvc.perform(post(root).header("Authorization", teacherAuth).contentType("application/json").content(payload))
                .andExpect(jsonPath("$.data.selection.graphVersion").value(1))
                .andExpect(jsonPath("$.data.createdAt").isString())
                .andReturn().getResponse().getContentAsByteArray();
        long referenceId = json.readTree(saved).path("data").path("id").asLong();
        mvc.perform(put("/api/knowledge/nodes/{id}", node).param("expectedVersion", "1")
                        .header("Authorization", teacherAuth).contentType("application/json").content("{\"nodeName\":\"join\"}"))
                .andExpect(jsonPath("$.data.nodeName").value("join"));
        mvc.perform(post(root).header("Authorization", teacherAuth).contentType("application/json").content(payload))
                .andExpect(jsonPath("$.code").value(409));
        mvc.perform(get(root).header("Authorization", teacherAuth).param("courseId", course.toString()))
                .andExpect(jsonPath("$.data[0].id").value((int) referenceId))
                .andExpect(jsonPath("$.data[0].nodeCount").value(1))
                .andExpect(jsonPath("$.data[0].snapshot").doesNotExist());
        mvc.perform(get(root + "/{id}", referenceId).header("Authorization", teacherAuth).param("courseId", course.toString()))
                .andExpect(jsonPath("$.data.selection.nodes[0].nodeName").value("merge"));
    }

    @Test
    void oneLockedCourseDoesNotBlockAnotherCourseOrReaders() throws Exception {
        Long first = course(), second = course();
        var locked = new CountDownLatch(1);
        var release = new CompletableFuture<Void>();
        var pool = Executors.newSingleThreadExecutor();
        try {
            var holder = pool.submit(() -> transaction.executeWithoutResult(status -> {
                classes.lockOwnedClass(first, teacherId).orElseThrow();
                locked.countDown();
                release.orTimeout(10, TimeUnit.SECONDS).join();
            }));
            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(version(first)).isZero();
            commands.createNode(teacherAuth, node(second, "A", null), 0L);
            assertThat(version(second)).isOne();
            release.complete(null);
            holder.get(5, TimeUnit.SECONDS);
        } finally {
            release.cancel(true);
            pool.shutdownNow();
        }
    }

    private <T> List<T> race(Callable<T> work) throws Exception {
        int workers = 6;
        var start = new CyclicBarrier(workers);
        var pool = Executors.newFixedThreadPool(workers);
        try {
            var futures = IntStream.range(0, workers).mapToObj(i -> pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return work.call();
            })).toList();
            var result = new java.util.ArrayList<T>();
            for (var future : futures) result.add(future.get(20, TimeUnit.SECONDS));
            return result;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void competingWritersCannotOverwriteTheSameVersionAndRetriesReuseOneReference() throws Exception {
        Long course = course();
        var results = race(() -> {
            try {
                commands.createNode(teacherAuth, node(course, UUID.randomUUID().toString(), null), 0L);
                return 200;
            } catch (BusinessException ex) {
                return ex.getCode();
            }
        });
        assertThat(results).containsExactlyInAnyOrder(200, 409, 409, 409, 409, 409);
        assertThat(version(course)).isOne();
        var saved = nodes.findByCourseIdAndDeletedFalse(course);
        assertThat(saved).hasSize(1);
        var request = new KnowledgeReferenceRequest(course, course, 1L, List.of(saved.get(0).getId()));
        assertThat(race(() -> references.confirm(teacherAuth, request).id()).stream().distinct()).hasSize(1);
        assertThat(references.history(teacherAuth, course, null)).hasSize(1);
    }
}
