package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.PythonAdditionsController;
import com.smartcourse.backend.teaching.dto.PythonAdditions.*;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.PythonCourse;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;

import static com.smartcourse.backend.teaching.dto.PythonAdditions.Status.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:python_additions;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/teaching-test-uploads",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class PythonAdditionServiceTest {
    private static final AtomicLong TEACHERS = new AtomicLong(820100L);
    @Autowired PythonAdditionService service;
    @Autowired PythonAdditionsController controller;
    @Autowired PythonMap template;
    @Autowired GraphCommands commands;
    @Autowired GraphRevisions revisions;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired KnowledgeEdgeRepository edges;
    @Autowired TeachingClassRepository rooms;
    @Autowired TransactionTemplate transaction;

    private long owner;
    private Long course;
    private String auth;

    @BeforeEach
    void course() {
        owner = TEACHERS.incrementAndGet();
        auth = "Bearer user-" + owner;
        course = room(PythonCourse.TITLE);
    }

    private Long room(String title) {
        var room = new TeachingClass();
        room.setTeacherId(owner);
        room.setClassName("模板增补测试班");
        room.setSemester("秋季");
        room.setCourseInfoJson("{\"courseName\":\"" + title + "\"}");
        room.setStatus("OPEN");
        return rooms.saveAndFlush(room).getId();
    }

    private KnowledgeNode seed(String code, String name) {
        var point = new KnowledgeNode();
        point.setCourseId(course);
        point.setNodeCode(code);
        point.setNodeName(name);
        point.setSourceType("MANUAL");
        point.setStatus("CONFIRMED");
        point.setDescription("教师自编内容");
        point.setDifficulty("进阶");
        point.setLevel(0);
        point.setSourceLocation("演示讲义 · 第 3 页");
        point.setSourceQuote("合成引文");
        point.setCatalogNodeId(81L);
        return nodes.saveAndFlush(point);
    }

    private Preview preview(String... codes) {
        return service.preview(auth, new Selection(course, 0L, List.of(codes)));
    }

    private Item firstLeaf() {
        return preview().items().stream().filter(i -> i.parentCode() != null && i.status() == MISSING)
                .findFirst().orElseThrow();
    }

    private Item item(Preview preview, String code) {
        return preview.items().stream().filter(i -> code.equals(i.code())).findFirst().orElseThrow();
    }

    private Confirmation confirm(Preview preview, String... codes) {
        return new Confirmation(course, preview.graphVersion(), List.of(codes), preview.fingerprint());
    }

    private void rejects(int status, ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(status));
    }

    @Test
    void readsOnlyUntilConfirmedAndAddsParentsExactlyAsReviewed() throws Exception {
        var original = seed("LOCAL", "教师自建点");
        var leaf = firstLeaf();
        var review = preview(leaf.code());
        assertThat(review.requiredCodes()).containsExactly(leaf.parentCode());
        assertThat(review.addedCodes()).containsExactly(leaf.parentCode(), leaf.code());
        assertThat(review.links()).contains(new Link(leaf.parentCode(), leaf.code(), "CONTAINS"));
        assertThat(review.fingerprint()).hasSize(64);
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(1);
        assertThat(edges.inCourse(course)).isEmpty();
        assertThat(revisions.current(course)).isZero();

        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        String url = "/api/knowledge/v1/python-template/";
        String json = "{\"courseId\":" + course + ",\"expectedVersion\":0,\"codes\":[\"" + leaf.code() + "\"]";
        mvc.perform(post(url + "preview-additions").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content(json + "}"))
                .andExpect(jsonPath("$.data.fingerprint").value(review.fingerprint()))
                .andExpect(jsonPath("$.data.requiredCodes[0]").value(leaf.parentCode()));
        mvc.perform(post(url + "confirm-additions").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content(json + ",\"fingerprint\":\"" + review.fingerprint() + "\"}"))
                .andExpect(jsonPath("$.data.addedNodes").value(2))
                .andExpect(jsonPath("$.data.addedEdges").value(review.links().size()))
                .andExpect(jsonPath("$.data.graphVersion").value(1));
        assertThat(revisions.current(course)).isEqualTo(1);
        var child = nodes.findByCourseIdAndNodeCodeAndDeletedFalse(course, leaf.code()).get(0);
        var parent = nodes.findByCourseIdAndNodeCodeAndDeletedFalse(course, leaf.parentCode()).get(0);
        assertThat(child.getParentId()).isEqualTo(parent.getId());
        assertThat(child.getLevel()).isGreaterThan(parent.getLevel());
        assertThat(child.getSourceType()).isEqualTo("TEMPLATE");
        assertThat(child.getStatus()).isEqualTo("CONFIRMED");
        assertThat(child.getSourceQuote()).isNull();
        assertThat(edges.inCourse(course)).anySatisfy(e -> {
            assertThat(e.getRelationType()).isEqualTo("CONTAINS");
            assertThat(e.getTargetNodeId()).isEqualTo(child.getId());
            assertThat(e.getSourceNodeId()).isEqualTo(parent.getId());
        });
        var after = nodes.findById(original.getId()).orElseThrow();
        assertThat(after.getSourceQuote()).isEqualTo("合成引文");
        assertThat(after.getCatalogNodeId()).isEqualTo(81);
        assertThat(after.getSourceLocation()).isEqualTo(original.getSourceLocation());
        assertThat(after.getSourceType()).isEqualTo("MANUAL");
        assertThat(after.getDescription()).isEqualTo("教师自编内容");
        rejects(409, () -> service.confirm(auth, confirm(review, leaf.code())));
    }

    @Test
    void expandsTheExistingStarterWithoutReparentingItsTwelveTopicsOrEditingOldEdges() {
        template.initialize(auth, course, 0L);
        var before = nodes.findByCourseIdAndDeletedFalse(course);
        var original = before.stream().map(KnowledgeNode::getId).toList();
        var oldEdges = edges.inCourse(course).stream().map(e -> e.getId()).toList();
        var catalog = service.preview(auth, new Selection(course, 1L, List.of()));
        assertThat(catalog.items()).hasSizeGreaterThan(12);
        assertThat(catalog.items()).filteredOn(i -> i.status() == EXISTING).hasSize(12);
        var missing = catalog.items().stream().filter(i -> i.status() == MISSING).map(Item::code).toList();
        var review = service.preview(auth, new Selection(course, 1L, missing));
        var reversed = new ArrayList<>(missing);
        Collections.reverse(reversed);
        var receipt = service.confirm(auth, new Confirmation(course, 1L, reversed, review.fingerprint()));
        assertThat(receipt.graphVersion()).isEqualTo(2);
        assertThat(receipt.addedNodes()).isEqualTo(missing.size());
        assertThat(receipt.nodeIds()).hasSize(missing.size());
        assertThat(receipt.nodeIds().values()).allMatch(id -> id > 0 && !original.contains(id));
        assertThat(edges.inCourse(course)).hasSize(oldEdges.size() + review.links().size());
        assertThat(edges.inCourse(course)).filteredOn(e -> "CONTAINS".equals(e.getRelationType()))
                .noneMatch(e -> original.contains(e.getTargetNodeId()));
        assertThat(edges.inCourse(course)).extracting(e -> e.getId()).containsAll(oldEdges);
        assertThat(nodes.findAllById(original)).hasSize(12).allMatch(n -> n.getParentId() == null && n.getLevel() == 0);
        var after = service.preview(auth, new Selection(course, 2L, List.of()));
        assertThat(after.items()).allMatch(i -> i.status() == EXISTING);
    }

    @Test
    void reusesExactUniqueParentsAtTheirExistingDepthAndPreservesSourceFields() {
        seed("LOCAL", "教师自建点");
        var leaf = firstLeaf();
        var parent = item(preview(), leaf.parentCode());
        var known = seed(parent.code(), parent.name());
        known.setLevel(6);
        nodes.saveAndFlush(known);
        var review = preview(leaf.code());
        assertThat(review.requiredCodes()).isEmpty();
        assertThat(item(review, parent.code()).existingId()).isEqualTo(known.getId());
        var receipt = service.confirm(auth, confirm(review, leaf.code()));
        assertThat(receipt.nodeIds()).containsOnlyKeys(leaf.code());
        var inserted = nodes.findById(receipt.nodeIds().get(leaf.code())).orElseThrow();
        assertThat(inserted.getLevel()).isEqualTo(7);
        assertThat(inserted.getParentId()).isEqualTo(known.getId());
        var preserved = nodes.findById(known.getId()).orElseThrow();
        assertThat(preserved.getSourceType()).isEqualTo("MANUAL");
        assertThat(preserved.getSourceQuote()).isEqualTo("合成引文");
        assertThat(preserved.getLevel()).isEqualTo(6);
    }

    @Test
    void detectsAmbiguousAndUnconfirmedMatchesAndBlocksDescendants() {
        seed("LOCAL", "教师自建点");
        var catalog = preview();
        var leaves = catalog.items().stream().filter(i -> i.parentCode() != null).limit(5).toList();
        seed("LOCAL1", leaves.get(0).name());
        seed(leaves.get(1).code().toLowerCase(Locale.ROOT), "编码另有所指");
        seed(leaves.get(2).code(), leaves.get(2).name());
        seed("LOCAL2", " " + leaves.get(2).name() + " ");
        var draft = seed(leaves.get(3).code(), leaves.get(3).name());
        draft.setStatus("DRAFT");
        nodes.saveAndFlush(draft);
        var parent = item(catalog, leaves.get(4).parentCode());
        seed("LOCAL3", parent.name());

        var report = preview();
        assertThat(item(report, leaves.get(0).code()).reason()).contains("同名");
        assertThat(item(report, leaves.get(1).code()).reason()).contains("编码");
        assertThat(item(report, leaves.get(2).code()).reason()).contains("多个同名");
        assertThat(item(report, leaves.get(3).code()).reason()).contains("尚未确认");
        assertThat(item(report, leaves.get(4).code()).reason()).contains("上级");
        for (var leaf : leaves) {
            assertThat(item(report, leaf.code()).status()).isEqualTo(CONFLICT);
            rejects(409, () -> preview(leaf.code()));
            rejects(409, () -> service.confirm(auth, confirm(report, leaf.code())));
        }
        assertThat(revisions.current(course)).isZero();
    }

    @Test
    void rejectsStaleSelectionAndVersionAndUnauthorisedRequestsWithoutMutatingTheGraph() {
        rejects(409, () -> preview());
        seed("LOCAL", "教师自建点");
        var leaf = firstLeaf();
        var review = preview(leaf.code());
        var valid = confirm(review, leaf.code());
        var request = new Selection(course, 0L, List.of());
        rejects(401, () -> service.preview(null, request));
        rejects(403, () -> service.preview("Bearer user-999999", request));
        rejects(403, () -> service.confirm("Bearer user-999999", valid));
        long second = room(PythonCourse.TITLE);
        rejects(403, () -> service.preview(auth, new Selection(second, 0L, List.of())));
        long other = room("另一门课");
        rejects(400, () -> service.preview(auth, new Selection(other, 0L, List.of())));
        rejects(400, () -> preview("UNKNOWN"));
        rejects(400, () -> preview(leaf.code(), leaf.code()));
        rejects(400, () -> service.confirm(auth, confirm(review)));
        rejects(400, () -> service.confirm(auth, new Confirmation(course, 0L, List.of(leaf.code()), null)));
        rejects(409, () -> service.confirm(auth, confirm(review, leaf.parentCode())));
        rejects(409, () -> service.confirm(auth, confirm(review, leaf.code(), leaf.parentCode())));
        rejects(409, () -> service.confirm(auth, new Confirmation(course, 0L, List.of(leaf.code()), "outdated")));
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(1);
        assertThat(revisions.current(course)).isZero();
        commands.createNode(auth, new CreateKnowledgeNodeRequest(course, null, "教师修改", "LOCAL2",
                "内容", "基础", null, null), 0L);
        rejects(409, () -> service.confirm(auth, valid));
        assertThat(revisions.current(course)).isEqualTo(1);
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(2);
    }

    @Test
    void closedCoursesCannotUseAnEarlierApproval() {
        seed("LOCAL", "教师自建点");
        var code = firstLeaf().code();
        var valid = confirm(preview(code), code);
        var room = rooms.findById(course).orElseThrow();
        room.setStatus("ARCHIVED");
        rooms.saveAndFlush(room);
        rejects(409, () -> service.confirm(auth, valid));
        assertThat(revisions.current(course)).isZero();
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(1);
    }

    @Test
    void rollsBackInsertedParentsChildrenEdgesAndVersionTogetherWhenTheTransactionFails() {
        seed("LOCAL", "教师自建点");
        var code = firstLeaf().code();
        var request = confirm(preview(code), code);
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            service.confirm(auth, request);
            nodes.flush();
            edges.flush();
            assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(3);
            assertThat(edges.inCourse(course)).isNotEmpty();
            throw new IllegalStateException("rollback witness");
        })).hasMessage("rollback witness");
        assertThat(revisions.current(course)).isZero();
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(1);
        assertThat(edges.inCourse(course)).isEmpty();
        assertThat(service.confirm(auth, request).addedNodes()).isEqualTo(2);
    }

    @Test
    void concurrentApprovalOfOnePreviewOnlyWritesOneRevision() throws Exception {
        seed("LOCAL", "教师自建点");
        var code = firstLeaf().code();
        var request = confirm(preview(code), code);
        var pool = Executors.newFixedThreadPool(2);
        var start = new CyclicBarrier(2);
        Callable<Integer> action = () -> {
            start.await(10, TimeUnit.SECONDS);
            try {
                service.confirm(auth, request);
                return 200;
            } catch (BusinessException ex) {
                return ex.getCode();
            }
        };
        try {
            var first = pool.submit(action);
            var second = pool.submit(action);
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(revisions.current(course)).isEqualTo(1);
            assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(3);
        } finally {
            pool.shutdownNow();
        }
    }
}
