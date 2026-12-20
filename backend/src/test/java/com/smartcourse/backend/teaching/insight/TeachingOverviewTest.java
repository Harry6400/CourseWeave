package com.smartcourse.backend.teaching.insight;

import com.smartcourse.backend.teaching.RegisteredTeacherTest;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeEdgeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.service.PythonCourse;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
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
class TeachingOverviewTest extends RegisteredTeacherTest {
    @Autowired TeachingOverview overview;
    @Autowired GraphCommands commands;
    @Autowired EntityManager em;

    private long room(long teacher, String title, String status) {
        var room = new TeachingClass();
        room.setTeacherId(teacher);
        room.setClassName("教学班" + UUID.randomUUID());
        room.setCourseInfoJson("{\"courseName\":\"" + title + "\",\"memo\":\"private course info\"}");
        room.setStatus(status);
        room.setSemester("冬");
        em.persist(room);
        return room.getId();
    }

    private long point(long course, int version) {
        return commands.createNode(teacherAuth, new CreateKnowledgeNodeRequest(course, null, "概念"+version,
                "C"+version,"private details", "入门",0,null), (long) version).getId();
    }

    private long file(long classId, String tags) {
        var f = new CourseResource();
        f.setClassId(classId);
        f.setUploaderId(teacherId);
        f.setResourceTitle("本班讲义");
        f.setResourceType("DOC");
        f.setKnowledgeNodeIdsJson(tags);
        f.setFileUrl("private material");
        f.setSortOrder(0);
        f.setPreviewStatus("READY");
        f.setDownloadEnabled(false);
        em.persist(f);
        return f.getId();
    }

    private Long member(String role) {
        var user = new User();
        user.setUserType(role);
        user.setRealName("private student identity");
        user.setUsername("overview-"+UUID.randomUUID());
        user.setStatus("ENABLED");
        user.setPasswordHash("unused");
        em.persist(user);
        return user.getId();
    }

    private void join(long room, long member) {
        var enrollment = new ClassStudent();
        enrollment.setClassId(room);
        enrollment.setStudentId(member);
        enrollment.setJoinedAt(LocalDateTime.now());
        enrollment.setStatus("ACTIVE");
        em.persist(enrollment);
    }

    @Test
    void dashboardCountsDistinctStudentsAndLoadsOnlyConfirmedPrerequisitesAndLatestTitles() {
        long course = room(teacherId, PythonCourse.TITLE, "CLOSED");
        long second = room(teacherId, "python 编程与数据分析基础", "OPEN");
        long other = room(929, PythonCourse.TITLE, "OPEN");
        long unrelated = room(teacherId, "其它课程", "OPEN");
        long user = member("STUDENT");
        join(course, user);
        join(second, user);
        join(second, member("STUDENT"));
        join(second, member("TEACHER"));
        join(unrelated, member("STUDENT"));
        long first = point(course,0), last = point(course,1);
        commands.createEdge(teacherAuth, new CreateKnowledgeEdgeRequest(first,last,"PREREQUISITE",BigDecimal.ONE),2L);
        commands.createEdge(teacherAuth, new CreateKnowledgeEdgeRequest(first,last,"RELATED",BigDecimal.ONE),3L);
        for (int i=0;i<75;i++) file(second,"["+first+",\""+first+"\"]");
        long latest = file(course,"[]");
        file(other,"["+last+"]");
        file(unrelated,"["+last+"]");
        em.flush();
        em.clear();
        var stats = em.unwrap(Session.class).getSessionFactory().getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long start = stats.getPrepareStatementCount();
            var result = overview.read(teacherAuth);
            long sql = stats.getPrepareStatementCount() - start;
            assertThat(sql).isBetween(1L,10L);
            assertThat(result.rooms()).extracting(TeachingOverview.Room::id).containsExactly(course,second);
            assertThat(result.hasOtherCourses()).isTrue();
            assertThat(result.studentCount()).isEqualTo(2);
            assertThat(result.confirmedCount()).isEqualTo(2);
            assertThat(result.graph().graphVersion()).isEqualTo(4);
            assertThat(result.graph().edges()).singleElement().satisfies(e->{
                assertThat(e.sourceNodeId()).isEqualTo(first);
                assertThat(e.targetNodeId()).isEqualTo(last);
            });
            assertThat(result.resourceCount()).isEqualTo(76);
            assertThat(result.recent()).hasSize(5);
            assertThat(result.recent().get(0).id()).isEqualTo(latest);
            assertThat(result.partial()).isFalse();
            assertThat(result.linked()).containsExactly(first);
            assertThat(result.toString()).doesNotContain("private");
            var all = overview.all(teacherAuth);
            assertThat(all.rooms()).extracting(TeachingOverview.CourseRoom::courseId)
                    .containsExactly(course, course, unrelated);
            assertThat(all.studentCount()).isEqualTo(3);
            assertThat(all.resourceCount()).isEqualTo(77);
            assertThat(all.nodeCount()).isEqualTo(2);
            assertThat(all.recent()).hasSize(6);
            assertThat(all.toString()).doesNotContain("private");
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    void groupsOnlyConfirmedMembersWithoutMakingMembershipAPrerequisite() {
        long course = room(teacherId, PythonCourse.TITLE, "OPEN");
        long root = point(course, 0), child = point(course, 1);
        long foreign = point(room(teacherId, "其它课程", "OPEN"), 0);
        commands.createEdge(teacherAuth, new CreateKnowledgeEdgeRequest(root,child,"CONTAINS",BigDecimal.ONE),2L);
        em.find(com.smartcourse.backend.entity.KnowledgeNode.class, root).setParentId(foreign);
        em.flush();
        em.clear();
        var graph = overview.read(teacherAuth).graph();
        assertThat(graph.edges()).isEmpty();
        assertThat(graph.nodes()).extracting(TeachingOverview.Topic::parentId).containsExactly(null, root);
    }

    @Test
    void damagedLegacyTagListsDoNotInventCoverageOrHideValidTags() {
        long course = room(teacherId, PythonCourse.TITLE, "OPEN");
        long first = point(course,0);
        point(course,1);
        file(course,"["+first+",{}]");
        file(course,"not JSON");
        file(course,"0".repeat(8200));
        em.flush();
        var data = overview.read(teacherAuth);
        assertThat(data.resourceCount()).isEqualTo(3);
        assertThat(data.partial()).isTrue();
        assertThat(data.linked()).containsExactly(first);
    }

    @Test
    void requiresAnIdentityAndDoesNotBorrowAnotherTeachersCourse() {
        room(920,PythonCourse.TITLE,"OPEN");
        room(teacherId,"旧课","OPEN");
        assertThatThrownBy(()->overview.read(null)).isInstanceOf(BusinessException.class);
        assertThat(overview.read(teacherAuth).rooms()).isEmpty();
        assertThat(overview.all(teacherAuth).rooms()).singleElement()
                .satisfies(r -> assertThat(r.courseName()).isEqualTo("旧课"));
    }
}
