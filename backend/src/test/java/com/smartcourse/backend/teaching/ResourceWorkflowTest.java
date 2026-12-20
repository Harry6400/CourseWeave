package com.smartcourse.backend.teaching;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.*;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.controller.ResourceController;
import com.smartcourse.backend.teaching.controller.TaskKnowledgeController;
import com.smartcourse.backend.teaching.dto.TeachingRequests.*;
import com.smartcourse.backend.teaching.repository.*;
import com.smartcourse.backend.teaching.service.KnowledgeGraphService;
import com.smartcourse.backend.teaching.service.KnowledgeLinkService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:workflow;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ResourceWorkflowTest {
    @TempDir static Path folder;
    @DynamicPropertySource static void files(DynamicPropertyRegistry props) {
        props.add("file.upload-dir", () -> folder.toString());
    }
    @Autowired ResourceController resources;
    @Autowired TaskKnowledgeController tasks;
    @Autowired UserRepository users;
    @Autowired KnowledgeGraphService graph;
    @Autowired KnowledgeLinkService links;
    @Autowired TeachingClassRepository classes;
    @Autowired CourseResourceRepository files;
    @Autowired ClassStudentRepository members;
    @Autowired VideoLearningLogRepository logs;
    Long teacher, first, second, other, point, foreign;
    String auth;

    Long addClass(String name, String title) {
        var c = new TeachingClass();
        c.setTeacherId(teacher);
        c.setClassName(name);
        c.setSemester("秋季");
        c.setClassType("COURSE");
        c.setStatus("OPEN");
        c.setCourseInfoJson("""
                {"courseName":"%s","catalogNodes":[{"id":11,"nodeType":"章","title":"合并"}]}
                """.formatted(title));
        return classes.saveAndFlush(c).getId();
    }
    Long addNode(Long course, String name) {
        return graph.createNode(auth, new CreateKnowledgeNodeRequest(course, null, name, null,
                null, null, null, null)).getId();
    }
    @BeforeEach void setup() {
        teacher = TeacherFixture.registered(users).getId();
        auth = "Bearer user-" + teacher;
        first = addClass("一班", "Python");
        second = addClass("二班", "Python");
        other = addClass("一班", "数据库");
        point = addNode(first, "内连接");
        foreign = addNode(other, "内连接");
    }
    MockMultipartFile notes() {
        return new MockMultipartFile("file", "example.md", "text/plain",
                "重新核对数据\n内连接只保留匹配行\ninnerjoin\n内连接的例子".getBytes(StandardCharsets.UTF_8));
    }
    CourseResource upload() {
        return resources.createTeachingResource(auth, first, 11L, teacher, "对照表", "CODE",
                null, List.of(point), true, null, notes()).getData();
    }

    @Test void mentionsLocateEvidenceWithoutSavingOrMatchingOtherCoursesOrPartialWords() {
        addNode(first, "join");
        var before = files.count();
        var hits = resources.mentions(auth, first, notes()).getData();
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).nodeId()).isEqualTo(point);
        assertThat(hits.get(0).location()).isEqualTo("第2段");
        assertThat(hits.get(0).fragmentCount()).isEqualTo(2);
        assertThat(hits.get(0).quote()).isEqualTo("内连接只保留匹配行");
        assertThat(files.count()).isEqualTo(before);
    }

    @Test void sameNameCannotReplaceIdentityAndEmptySelectionsCannotPublish() {
        assertThat(tasks.validate(auth, new TaskKnowledgeSelection(first, second, List.of(point, point))).getData()
                .knowledgeNodeIds()).containsExactly(point);
        for (var invalid : List.of(new TaskKnowledgeSelection(first, second, List.of(foreign)),
                new TaskKnowledgeSelection(first, other, List.of(point)), new TaskKnowledgeSelection(first, second, List.of()),
                new TaskKnowledgeSelection(second, second, List.of(point)))) {
            assertThatThrownBy(() -> tasks.validate(auth, invalid)).isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(() -> resources.createTeachingResource(auth, second, 11L, teacher,
                "示例", "CODE", null, List.of(foreign), true, null, notes())).hasMessageContaining("知识点");
        assertThatThrownBy(() -> resources.createTeachingResource(auth, second, 999L, teacher,
                "示例", "CODE", null, List.of(point), true, null, notes())).hasMessageContaining("章节");
    }

    @Test void reuseRejectsStaleAndDuplicateCopiesAndKeepsIndependentReferences() {
        var source = files.findById(upload().getId()).orElseThrow();
        var request = new ReuseRequest(second, point, source.getUpdatedAt());
        assertThatThrownBy(() -> resources.reuse(auth, source.getId(),
                new ReuseRequest(second, point, source.getUpdatedAt().minusMinutes(2)))).hasMessageContaining("变化");
        assertThatThrownBy(() -> resources.reuse(auth, source.getId(),
                new ReuseRequest(other, point, source.getUpdatedAt()))).hasMessageContaining("同一课程");
        var copy = resources.reuse(auth, source.getId(), request).getData();
        assertThat(copy.getFileUrl()).isEqualTo(source.getFileUrl());
        assertThat(copy.getId()).isNotEqualTo(source.getId());
        assertThat(copy.getClassId()).isEqualTo(second);
        assertThatThrownBy(() -> resources.reuse(auth, source.getId(), request)).hasMessageContaining("已有");
        resources.deleteResource(auth, source.getId());
        assertThat(resources.pageResources(auth, second, first, 11L, "CODE", "对照", 1, 1)
                .getData().getRecords()).extracting(CourseResource::getId).containsExactly(copy.getId());
        assertThatThrownBy(() -> links.validateCatalogUpdate(first, List.of())).hasMessageContaining("资源");
        assertThatThrownBy(() -> graph.deleteNode(auth, point)).hasMessageContaining("对照表");
        resources.deleteResource(auth, copy.getId());
        graph.deleteNode(auth, point);
        assertThatThrownBy(() -> tasks.validate(auth, new TaskKnowledgeSelection(first, second, List.of(point))))
                .hasMessageContaining("知识点");
    }

    @Test void overlappingIntervalsCountOnceAndSeekingOrOtherVideoIdsDoNotCount() {
        var student = TeacherFixture.registered(users);
        student.setUserType("STUDENT");
        var id = users.saveAndFlush(student).getId();
        var member = new ClassStudent();
        member.setStudentId(id);
        member.setStatus("ACTIVE");
        member.setClassId(first);
        member.setJoinedAt(LocalDateTime.now());
        members.saveAndFlush(member);
        var file = new MockMultipartFile("file", "lecture.mp4", "video/mp4", new byte[]{1});
        var video = resources.createTeachingResource(auth, first, 11L, teacher, "数据", "VIDEO",
                100, List.of(point), true, null, file).getData().getId();
        assertThat(resources.getResourceTracking(video, auth).getData()).containsEntry("coverageAvailable", false);
        for (var play : List.of(new CreateVideoLogRequest(video, id, 0, 30, 30, "PLAY", "a"),
                new CreateVideoLogRequest(video, id, 15, 40, 25, "PLAY", "b"),
                new CreateVideoLogRequest(video, id, 40, 100, 60, "SEEK", "b"))) {
            resources.createResourceVideoLog(play, "Bearer user-" + id);
        }
        var unrelated = new VideoLearningLog();
        unrelated.setVideoId(video);
        unrelated.setStudentId(id);
        unrelated.setActionType("PLAY");
        unrelated.setPlayStartSecond(0);
        unrelated.setPlayEndSecond(100);
        unrelated.setWatchedSeconds(100);
        unrelated.setEventAt(LocalDateTime.now());
        logs.saveAndFlush(unrelated);
        assertThat(resources.getResourceTracking(video, auth).getData()).containsEntry("learnerCount", 1)
                .containsEntry("coverageAvailable", true).containsEntry("averageCompletionRate", 40)
                .containsEntry("totalWatchedSeconds", 55L);
    }

    @Test void linksRequireHttpAndAreScopedLikeFiles() {
        assertThatThrownBy(() -> resources.createTeachingResource(auth, second, null, teacher,
                "地址", "LINK", null, List.of(), true, "file:///etc/hosts", null)).hasMessageContaining("HTTP");
        var link = resources.createTeachingResource(auth, second, null, teacher,
                "地址", "LINK", null, List.of(point), true, "https://example.org/course", null).getData();
        assertThat(link.getFileName()).isEqualTo("example.org");
        assertThat(resources.pageResources(auth, null, other, null, "LINK", null, 1, 1).getData().getRecords()).isEmpty();
    }
}
