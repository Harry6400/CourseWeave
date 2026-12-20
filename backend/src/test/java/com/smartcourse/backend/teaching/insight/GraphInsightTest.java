package com.smartcourse.backend.teaching.insight;

import com.smartcourse.backend.teaching.RegisteredTeacherTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.GraphInsightController;
import com.smartcourse.backend.teaching.dto.StudioRequests.EvidenceQuery;
import com.smartcourse.backend.teaching.dto.StudioRequests.Save;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.material.EditionService;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Fragment;
import com.smartcourse.backend.teaching.service.PythonCourse;
import com.smartcourse.backend.teaching.studio.LearningEvidence;
import com.smartcourse.backend.teaching.studio.StudioService;
import jakarta.persistence.EntityManager;
import java.util.*;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:graph_foundation;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/teaching-test-uploads",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Transactional
class GraphInsightTest extends RegisteredTeacherTest {
    private static final String TOPIC = "多键连接";
    @Autowired TeachingClassRepository classes;
    @Autowired GraphCommands graph;
    @Autowired CourseResourceRepository resources;
    @Autowired EditionService editions;
    @Autowired StudioService studio;
    @Autowired GraphInsightController controller;
    @Autowired LearningEvidence summary;
    @Autowired EntityManager em;

    private long room(String title, String status) {
        var room = new TeachingClass();
        room.setTeacherId(teacherId);
        room.setClassName(UUID.randomUUID().toString());
        room.setCourseInfoJson("{\"courseName\":\"" + title + "\"}");
        room.setSemester("秋");
        room.setStatus(status);
        return classes.saveAndFlush(room).getId();
    }

    private long node(long course, long version) {
        return graph.createNode(teacherAuth, new CreateKnowledgeNodeRequest(course, null,
                version == 0 ? TOPIC : "次要概念" + version, "M" + version, null, "基础", 0, null), version).getId();
    }

    private long upload(long course, String audience, Long previous, boolean confirm) {
        var file = new CourseResource();
        file.setUploaderId(teacherId);
        file.setClassId(course);
        file.setKnowledgeNodeIdsJson("[]");
        file.setResourceTitle("不应回传的材料名");
        file.setResourceType("VIDEO");
        file.setDownloadEnabled(false);
        file.setPreviewStatus("READY");
        file.setSortOrder(0);
        resources.saveAndFlush(file);
        var detail = editions.register(teacherAuth, course, file, previous, List.of(
                new Fragment(1, "第1页", null, "核对多键连接的匹配条件。")), audience);
        if (confirm) editions.confirm(teacherAuth, course, file.getId(), detail.version(), List.of(0), "演示");
        return file.getId();
    }

    private static Map<String, Object> design(long node, long version, String title) {
        var draft = new HashMap<String, Object>();
        for (var field : List.of("goal", "statement", "aiPolicy", "probes", "startAt", "dueAt"))
            draft.put(field, "教师私稿");
        draft.putAll(Map.of("title", title, "type", "HOMEWORK", "graphVersion", version,
                "knowledgeNodeIds", List.of(node, node), "resourceIds", List.of()));
        return draft;
    }

    private static Map<String, Object> observe(String task, String id, String alias) {
        return Map.of("task", task, "topic", TOPIC, "alias", alias, "id", id, "date", "今天", "help", "未记录",
                "facts", "私有观察", "levels", Collections.nCopies(5, "待核实"));
    }

    private static Map<String, Object> retest(String id, String result, String evidence) {
        return Map.of("source", id, "due", "", "variant", "新数据", "outcome", result, "evidence", evidence, "date", "");
    }

    @Test void countsLatestPerTaskAndUsesTheSameVerifiedEvidenceRulesAsStudio() throws Exception {
        long course = room(PythonCourse.TITLE, "OPEN"), group = room(PythonCourse.TITLE, "OPEN");
        long node = node(course, 0);
        var observations = List.of(observe("任务甲", "new", "代号1"), observe("任务甲", "old", "代号1 "),
                observe("任务甲", "pending", "代号2"), observe("任务甲", "unknown", "代号3"),
                observe("任务乙", "again", "代号1"), observe("任务乙", "absent", "代号4"));
        var retests = List.of(retest("new", "独立需练习", "未解释边界"), retest("old", "独立通过", "不再使用"),
                retest("pending", "待复测", ""), retest("unknown", "独立通过", ""),
                retest("again", "独立通过", "核对了来源行"), retest("absent", "缺席", ""));
        var state = studio.save(teacherAuth, course, group, new Save(0L, Map.of(
                "draft", design(node, 1, "任务甲"), "designs", List.of(design(node, 1, "任务乙")),
                "observations", observations, "practice", Map.of("retests", retests, "teams", List.of()))));
        var taskA = summary.summarize(teacherAuth, course, group, new EvidenceQuery(state.revision(), "任务甲", node)).all();
        var taskB = summary.summarize(teacherAuth, course, group, new EvidenceQuery(state.revision(), "任务乙", node)).all();
        var snapshot = controller.get(teacherAuth, course, group, 1L).getData();
        assertThat(snapshot.revision()).isEqualTo(state.revision());
        assertThat(snapshot.partialNotebook()).isFalse();
        assertThat(snapshot.nodes()).containsExactly(new GraphInsightQuery.Point(node, 0, 2, 5, 1, 1, 1));
        assertThat(snapshot.nodes().get(0).observed()).isEqualTo(taskA.people() + taskB.people());
        assertThat(new ObjectMapper().writeValueAsString(snapshot))
                .doesNotContain("任务甲", "任务乙", TOPIC, "代号", "私稿", "观察", "来源行");
        assertThat(controller.get(teacherAuth, course, course, 1L).getData().nodes()).isEmpty();
        node(course, 1);
        var stale = controller.get(teacherAuth, course, group, 2L).getData();
        assertThat(stale.partialNotebook()).isTrue();
        assertThat(stale.nodes()).isEmpty();
    }

    @Test void readsOnlyCurrentConfirmedExcerptsAndBoundsSqlRegardlessOfTopicCount() {
        long course = room(PythonCourse.TITLE, "OPEN"), group = room(PythonCourse.TITLE, "OPEN");
        long node = node(course, 0);
        for (int i = 1; i < 18; i++) node(course, i);
        upload(course, "," + group + ",", null, true);
        long prior = upload(course, "*", null, true);
        upload(course, "*", prior, false);
        assertThat(controller.get(teacherAuth, course, course, 18L).getData().nodes()).isEmpty();
        em.flush();
        em.clear();
        var stats = em.unwrap(Session.class).getSessionFactory().getStatistics();
        boolean previouslyEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long start = stats.getPrepareStatementCount();
            var view = controller.get(teacherAuth, course, group, 18L).getData();
            assertThat(stats.getPrepareStatementCount() - start).isBetween(1L, 6L);
            assertThat(view.partialMaterials()).isFalse();
            assertThat(view.nodes()).containsExactly(new GraphInsightQuery.Point(node, 1, 0, 0, 0, 0, 0));
            assertThat(view.toString()).doesNotContain("材料名", "匹配条件");
        } finally {
            stats.setStatisticsEnabled(previouslyEnabled);
        }
    }

    @Test void rejectsForeignArchivedAndStaleRequests() {
        long course = room(PythonCourse.TITLE, "OPEN"), archived = room(PythonCourse.TITLE, "ARCHIVED");
        long other = room("旧课", "OPEN");
        rejects(401, () -> controller.get(null, course, course, 0L));
        rejects(403, () -> controller.get("Bearer user-" + anotherTeacher(), course, course, 0L));
        rejects(403, () -> controller.get(teacherAuth, course, other, 0L));
        rejects(409, () -> controller.get(teacherAuth, course, archived, 0L));
        rejects(400, () -> controller.get(teacherAuth, other, other, 0L));
        rejects(409, () -> controller.get(teacherAuth, course, course, 1L));
    }

    @Test void ambiguousLegacyLinksAndBrokenRecordsNeverYieldOutcomes() throws Exception {
        var mapper = new ObjectMapper();
        var row = design(2, 3, "同名任务");
        var data = new HashMap<String, Object>();
        data.put("draft", row);
        data.put("observations", List.of(observe("同名任务", "id", "代号7")));
        var duplicateNames = NotebookCoverage.project(mapper.writeValueAsString(data), 3, Map.of(2L, TOPIC, 9L, TOPIC));
        assertThat(duplicateNames.outcomes()).isEmpty();
        assertThat(duplicateNames.partial()).isTrue();
        data.put("designs", List.of(row));
        var duplicateTask = NotebookCoverage.project(mapper.writeValueAsString(data), 3, Map.of(2L, TOPIC));
        assertThat(duplicateTask.outcomes()).isEmpty();
        assertThat(duplicateTask.partial()).isTrue();
        assertThat(NotebookCoverage.project("{", 3, Map.of()).partial()).isTrue();
        assertThat(NotebookCoverage.project(" ".repeat(400001), 3, Map.of()).partial()).isTrue();
    }

    private static void rejects(int code, org.assertj.core.api.ThrowableAssert.ThrowingCallable work) {
        assertThatThrownBy(work).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }
}
