package com.smartcourse.backend.teaching;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.NodeUsageController;
import com.smartcourse.backend.teaching.dto.KnowledgeReferenceRequest;
import com.smartcourse.backend.teaching.dto.StudioRequests.Save;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.material.EditionService;
import com.smartcourse.backend.teaching.reference.ReferenceService;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Fragment;
import com.smartcourse.backend.teaching.studio.StudioService;
import java.util.List;
import java.util.Map;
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
class NodeUsageTest extends RegisteredTeacherTest {
    @Autowired TeachingClassRepository classes;
    @Autowired GraphCommands graph;
    @Autowired CourseResourceRepository resources;
    @Autowired EditionService editions;
    @Autowired StudioService studio;
    @Autowired ReferenceService references;
    @Autowired NodeUsageController usage;
    @Autowired jakarta.persistence.EntityManager em;

    private TeachingClass group(String name) {
        var row = new TeachingClass();
        row.setTeacherId(teacherId);
        row.setClassName(name);
        row.setCourseInfoJson("{\"courseName\":\"Python编程与数据分析基础\"}");
        row.setSemester("秋");
        row.setStatus("OPEN");
        return classes.saveAndFlush(row);
    }

    private Long node(Long course) {
        return graph.createNode(teacherAuth, new CreateKnowledgeNodeRequest(course,null,"多键连接","M",
                null,"基础",1,null),0L).getId();
    }

    private CourseResource file(Long course, String ids) {
        var row = new CourseResource();
        row.setUploaderId(teacherId);
        row.setClassId(course);
        row.setKnowledgeNodeIdsJson(ids);
        row.setResourceTitle("连接示例");
        row.setResourceType("VIDEO");
        row.setDownloadEnabled(false);
        row.setPreviewStatus("READY");
        row.setSortOrder(0);
        return resources.saveAndFlush(row);
    }

    @Test
    void projectsConfirmedPlacesOnlyAndLimitsClassVisibilityAndPrivateContent() {
        Long course = group("一班").getId();
        var second = group("二班");
        Long target = second.getId();
        Long point = node(course);
        var video = file(course, "[]");
        var detail = editions.register(teacherAuth, course, video, null, List.of(
                new Fragment(7, "00:00:00", 0, "left.merge(right)"),
                new Fragment(9, "00:00:23", 23, "尚未核实 merge(left)")), "," + target + ",");
        editions.confirm(teacherAuth,course,video.getId(),detail.version(),List.of(0),"演示");
        file(course,"[" + point + "0]");
        var design = Map.of("title","独立复测","type","HOMEWORK","graphVersion",1,
                "knowledgeNodeIds",List.of(point),"resourceIds",List.of(),"goal","复测",
                "statement","练习说明","aiPolicy","允许","probes","仅教师可见",
                "startAt","待定");
        Map<String,Object> draft = new java.util.HashMap<>(design);
        draft.put("dueAt","待定");
        studio.save(teacherAuth, course, target, new Save(0L, Map.of("draft", draft, "designs", List.of(draft))));
        references.confirm(teacherAuth,new KnowledgeReferenceRequest(course,target,1L,List.of(point)));
        var isolated = usage.get(teacherAuth,course,point,1L,List.of(course)).getData();
        assertThat(isolated.materials()).isEmpty();
        assertThat(isolated.designs()).isEmpty();
        assertThat(isolated.references()).isEmpty();
        var shared = usage.get(teacherAuth,course,point,1L,List.of(target)).getData();
        assertThat(shared.classId()).isEqualTo(target);
        assertThat(shared.materials()).hasSize(1);
        assertThat(shared.designs()).hasSize(2);
        assertThat(shared.references()).hasSize(1);
        var view = usage.get(teacherAuth,course,point,1L,null).getData();
        assertThat(view.partial()).isFalse();
        assertThat(view.materials()).singleElement().satisfies(row -> {
            assertThat(row.visibleTo()).singleElement().satisfies(v -> assertThat(v.id()).isEqualTo(target));
            assertThat(row.confirmed()).singleElement().satisfies(p -> {
                assertThat(p.second()).isZero();
                assertThat(p.fragmentNumber()).isEqualTo(7);
            });
        });
        assertThat(view.designs()).extracting(item -> item.archived()).containsExactly(false, true);
        assertThat(view.references()).hasSize(1);
        assertThat(view.toString()).doesNotContain("仅教师可见","尚未核实");
        second.setStatus("ARCHIVED");
        classes.saveAndFlush(second);
        assertThatThrownBy(() -> usage.get(teacherAuth,course,point,1L,List.of(target)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(409));
        var after = usage.get(teacherAuth,course,point,1L,null).getData();
        assertThat(after.references()).isEmpty();
        assertThat(after.materials().get(0).visibleTo()).isEmpty();
        assertThat(after.designs().get(0).classOpen()).isFalse();
    }

    @Test
    void anotherRoomsNewerFilesCannotCrowdOutTheOnlyVisibleEdition() {
        Long course = group("同名班").getId();
        Long target = group("同名班").getId();
        Long point = node(course);
        var video = file(course, "[]");
        var detail = editions.register(teacherAuth, course, video, null, List.of(
                new Fragment(5, "00:00:00", 0, "left.merge(right)")), "," + target + ",");
        editions.confirm(teacherAuth,course,video.getId(),detail.version(),List.of(0),"演示");
        // Legacy attachments have no edition row and are visible to their owning class only.
        var legacy = file(target, "[" + point + "]");
        for (int i = 0; i < 41; i++) file(course, "[" + point + "]");
        var broad = usage.get(teacherAuth,course,point,1L,null).getData();
        assertThat(broad.materials()).hasSize(40).noneMatch(m -> m.id().equals(video.getId()));
        assertThat(broad.partial()).isTrue();
        var narrow = usage.get(teacherAuth,course,point,1L,List.of(target)).getData();
        assertThat(narrow.partial()).isFalse();
        assertThat(narrow.materials()).extracting(m -> m.id()).containsExactly(legacy.getId(), video.getId());
        assertThat(narrow.materials()).allSatisfy(m ->
                assertThat(m.visibleTo()).singleElement().satisfies(a -> assertThat(a.id()).isEqualTo(target)));
        assertThat(narrow.materials().get(1).confirmed().get(0).fragmentNumber()).isEqualTo(5);
    }

    @Test
    void onlyTheEditionWithAdditionalFragmentsOffersTheFullList() {
        Long course = group("授课班").getId();
        Long point = node(course);
        for (int count : List.of(5, 4)) {
            var video = file(course, "[" + point + "]");
            editions.register(teacherAuth, course, video, null, List.of(), "*");
            // A historical edition can retain more hits than today's candidate generator suggests.
            String hits = java.util.stream.IntStream.rangeClosed(1, count)
                    .mapToObj(i -> """
                            {"nodeId":%d,"number":%d,"location":"示例","quote":"left.merge(right)"}
                            """.formatted(point, i * 2))
                    .collect(java.util.stream.Collectors.joining(",", "[", "]"));
            em.createQuery("update MaterialEdition e set e.confirmed = :hits where e.id = :id")
                    .setParameter("hits", hits).setParameter("id", video.getId()).executeUpdate();
        }
        var answer = usage.get(teacherAuth,course,point,1L,List.of(course)).getData();
        assertThat(answer.partial()).isTrue();
        assertThat(answer.materials()).extracting(m -> m.moreConfirmed()).containsExactly(false, true);
        assertThat(answer.materials()).allSatisfy(m -> assertThat(m.confirmed())
                .extracting(p -> p.fragmentNumber()).containsExactly(2,4,6,8));
    }

    @Test
    void corruptNotebookDoesNotHideOtherSourcesOrMarkAnotherClassIncomplete() {
        Long course = group("一班").getId();
        Long other = group("二班").getId();
        Long point = node(course);
        var legacy = file(course, "[" + point + "]");
        studio.save(teacherAuth, course, course, new Save(0L, Map.of()));
        references.confirm(teacherAuth, new KnowledgeReferenceRequest(course, course, 1L, List.of(point)));
        for (String content : List.of(
                "{\"draft\":" + point,
                "[" + point + "]",
                "{\"draft\":{\"knowledgeNodeIds\":\"" + point + "\"}}",
                "{\"designs\":{\"secret\":{\"knowledgeNodeIds\":[" + point + "]}}}")) {
            em.createQuery("update TeachingNotebook b set b.content = :json where b.classId = :room")
                    .setParameter("json", content).setParameter("room", course).executeUpdate();
            var view = usage.get(teacherAuth, course, point, 1L, List.of(course)).getData();
            assertThat(view.partial()).as("invalid notebook %s", content).isTrue();
            assertThat(view.designs()).isEmpty();
            assertThat(view.references()).hasSize(1);
            assertThat(view.materials()).singleElement().satisfies(item -> {
                assertThat(item.id()).isEqualTo(legacy.getId());
                assertThat(item.confirmed()).isEmpty();
            });
        }
        var isolated = usage.get(teacherAuth, course, point, 1L, List.of(other)).getData();
        assertThat(isolated.partial()).isFalse();
        assertThat(isolated.materials()).isEmpty();
        assertThat(isolated.designs()).isEmpty();
        assertThat(isolated.references()).isEmpty();
    }

    @Test
    void emptyEvidenceIsCompleteButMalformedEvidenceMustNeverSupplyAQuote() {
        Long course = group("一班").getId();
        Long point = node(course);
        var video = file(course, "[" + point + "]");
        editions.register(teacherAuth, course, video, null, List.of(), "*");
        var empty = usage.get(teacherAuth, course, point, 1L, List.of(course)).getData();
        assertThat(empty.partial()).isFalse();
        assertThat(empty.materials()).singleElement().satisfies(m -> assertThat(m.confirmed()).isEmpty());

        for (String hits : List.of(
                "[{\"nodeId\":" + point,
                "{\"nodeId\":" + point + "}",
                "[{\"nodeId\":" + point + ",\"quote\":\"   \"}]",
                "[{\"nodeId\":" + point + ",\"quote\":42}]",
                "[{\"nodeId\":" + point + ".5,\"quote\":\"错误引文\"}]",
                "[{\"nodeId\":\"" + point + "\",\"quote\":\"错误引文\"}]")) {
            em.createQuery("update MaterialEdition e set e.confirmed = :hits where e.id = :id")
                    .setParameter("hits", hits).setParameter("id", video.getId()).executeUpdate();
            var view = usage.get(teacherAuth, course, point, 1L, List.of(course)).getData();
            assertThat(view.materials()).singleElement().satisfies(m -> {
                assertThat(m.id()).isEqualTo(video.getId());
                assertThat(m.confirmed()).as("invalid evidence %s", hits).isEmpty();
                assertThat(m.moreConfirmed()).isFalse();
            });
            assertThat(view.partial()).isTrue();
        }
    }

    @Test
    void refusesOtherTeachersAndStaleGraphs() {
        Long course = group("一班").getId();
        Long point = node(course);
        assertThatThrownBy(() -> usage.get("Bearer user-" + anotherTeacher(),course,point,1L,null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(403));
        assertThatThrownBy(() -> usage.get(teacherAuth,course,point,0L,null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(409));
    }
}
