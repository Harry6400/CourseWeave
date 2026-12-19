package com.smartcourse.backend.teaching;

import com.smartcourse.backend.entity.*;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.controller.AiController;
import com.smartcourse.backend.teaching.controller.VideoController;
import com.smartcourse.backend.teaching.dto.TeachingRequests.VideoEvent;
import com.smartcourse.backend.teaching.entity.AiResult;
import com.smartcourse.backend.teaching.repository.*;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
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
        "spring.datasource.url=jdbc:h2:mem:media;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class TeachingMediaAccessTest {
    @TempDir static Path folder;
    @DynamicPropertySource
    static void files(DynamicPropertyRegistry registry) {
        registry.add("file.upload-dir", () -> folder.toString());
    }

    @Autowired UserRepository users;
    @Autowired ClassStudentRepository memberships;
    @Autowired TeachingClassRepository classes;
    @Autowired VideoController videos;
    @Autowired VideoLearningLogRepository logs;
    @Autowired AiController ai;
    @Autowired AiResultRepository results;

    private Long teacher, other, student, classA, classB;
    private ClassStudent enrollment;
    private final MockMultipartFile demo = new MockMultipartFile("file", "sample.mp4", "video/mp4", new byte[]{1, 2, 3});

    private Long actor(String type) {
        User user = new User();
        user.setUserType(type);
        user.setUsername(UUID.randomUUID().toString());
        user.setRealName(type);
        user.setStatus("ENABLED");
        user.setPasswordHash("unused");
        return users.saveAndFlush(user).getId();
    }

    private Long group(String name) {
        var group = new TeachingClass();
        group.setTeacherId(teacher);
        group.setClassName(name);
        group.setCourseInfoJson("{\"courseName\":\"Python\"}");
        group.setSemester("秋季");
        group.setStatus("OPEN");
        return classes.saveAndFlush(group).getId();
    }

    private String auth(Long id) { return "Bearer user-" + id; }

    @BeforeEach
    void setup() {
        teacher = actor("TEACHER");
        other = actor("TEACHER");
        student = actor("STUDENT");
        classA = group("一班");
        classB = group("二班");
        enrollment = new ClassStudent();
        enrollment.setStudentId(student);
        enrollment.setClassId(classA);
        enrollment.setJoinedAt(LocalDateTime.now());
        enrollment.setStatus("ACTIVE");
        memberships.saveAndFlush(enrollment);
    }

    private Long upload(Long classId) {
        return videos.uploadVideo(demo, classId, teacher, "测试视频", null, null, 120, 1, auth(teacher)).getData().getId();
    }

    @Test
    void actualClassMembershipControlsVisibilityAndOnlyTeacherCanManage() {
        Long a = upload(classA);
        Long b = upload(classB);
        assertThat(videos.listVideos(null, auth(teacher)).getData()).hasSize(2);
        assertThat(videos.listVideos(null, auth(student)).getData()).singleElement().satisfies(v -> {
            assertThat(v.getId()).isEqualTo(a);
            assertThat(folder.resolve(v.getFileUrl().substring("/uploads/".length()))).hasSize(3);
        });
        assertThat(videos.listVideos(null, auth(other)).getData()).isEmpty();
        assertThatThrownBy(() -> videos.listVideos(classB, auth(student))).hasMessageContaining("无权");
        assertThatThrownBy(() -> videos.getVideo(b, auth(student))).hasMessageContaining("无权");
        assertThatThrownBy(() -> videos.getVideo(a, null)).hasMessageContaining("登录");
        assertThatThrownBy(() -> videos.uploadVideo(demo, classA, other, "test", null, null, 1, 0, auth(teacher)))
                .hasMessageContaining("上传人");
        assertThatThrownBy(() -> videos.updateVideo(a, Map.of("title", "bad"), auth(other))).hasMessageContaining("无权");
        assertThatThrownBy(() -> videos.deleteVideo(a, auth(student))).hasMessageContaining("账号");
        videos.updateVideo(a, Map.of("title", "新标题"), auth(teacher));
        assertThat(videos.getVideo(a, auth(student)).getData().getTitle()).isEqualTo("新标题");
        videos.deleteVideo(a, auth(teacher));
        assertThatThrownBy(() -> videos.getVideoProgress(a, auth(student))).hasMessageContaining("不存在");
    }

    @Test
    void onlyOwnPositiveVideoProgressExcludingSeekAndDeletedLogs() {
        Long a = upload(classA);
        Long b = upload(classB);
        var play = new VideoEvent(student, 0, 15, 15, "PLAY", "s");
        assertThatThrownBy(() -> videos.createVideoLog(b, play, auth(student))).hasMessageContaining("本班");
        assertThatThrownBy(() -> videos.createVideoLog(a, new VideoEvent(other, 0, 5, 5, "PLAY", "s"), auth(student)))
                .hasMessageContaining("本人");
        assertThatThrownBy(() -> videos.createVideoLog(a, new VideoEvent(student, 0, 121, 121, "PLAY", "s"), auth(student)))
                .hasMessageContaining("时长");
        var log = videos.createVideoLog(a, play, auth(student)).getData();
        assertThat(log.getVideoId()).isEqualTo(a);
        assertThat(log.getResourceId()).isNull();
        assertThat(videos.createVideoLog(a, new VideoEvent(student, 40, 5, 35, "SEEK", "s"), auth(student))
                .getData().getWatchedSeconds()).isZero();
        var resource = videos.createVideoLog(a, play, auth(student)).getData();
        resource.setVideoId(-a);
        resource.setResourceId(a);
        logs.saveAndFlush(resource);
        var removed = videos.createVideoLog(a, play, auth(student)).getData();
        removed.setDeleted(true);
        logs.saveAndFlush(removed);
        assertThat(videos.getVideoProgress(a, auth(student)).getData()).containsEntry("watchedSeconds", 15L);
        assertThatThrownBy(() -> videos.getVideoProgress(-a, auth(student))).hasMessageContaining("编号");
        enrollment.setDeleted(true);
        memberships.saveAndFlush(enrollment);
        assertThatThrownBy(() -> videos.getVideoProgress(a, auth(student))).hasMessageContaining("本班");
    }

    @Test
    void legacyAiResultRequiresTeacherOfTheActualClass() {
        var result = new AiResult();
        result.setResultType("DEMO");
        result.setTargetType("VIDEO");
        result.setTargetId(1L);
        result.setClassId(classB);
        result.setStatus("READY");
        var id = results.saveAndFlush(result).getId();
        assertThat(ai.getResult(id, auth(teacher)).getData().getId()).isEqualTo(id);
        assertThatThrownBy(() -> ai.getResult(id, auth(other))).hasMessageContaining("无权");
        assertThatThrownBy(() -> ai.getResult(id, auth(student))).hasMessageContaining("账号");
        assertThatThrownBy(() -> ai.getResult(id, null)).hasMessageContaining("登录");
    }
}
