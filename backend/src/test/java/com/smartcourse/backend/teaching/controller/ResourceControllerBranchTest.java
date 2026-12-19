package com.smartcourse.backend.teaching.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.TeacherFixture;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateResourceRequest;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:resourceBranch;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ResourceControllerBranchTest {
    @TempDir static Path folder;

    @DynamicPropertySource
    static void files(DynamicPropertyRegistry registry) {
        registry.add("file.upload-dir", () -> folder.toString());
    }

    @Autowired ResourceController controller;
    @Autowired UserRepository users;
    @Autowired TeachingClassRepository classes;

    private Long teacher;
    private String auth;

    @BeforeEach
    void registerTeacher() {
        teacher = TeacherFixture.registered(users).getId();
        auth = "Bearer user-" + teacher;
    }

    @Test
    void uploadEndpointsCoverDefaultMetadataAndResourceCreation() {
        var anonymousFile = new MockMultipartFile("file", null, null, "abc".getBytes(StandardCharsets.UTF_8));
        var upload = controller.uploadFile(anonymousFile, auth).getData();
        assertThat(upload.fileUrl()).startsWith("/uploads/");
        assertThat(folder.resolve(upload.fileUrl().substring("/uploads/".length()))).hasContent("abc");
        assertThat(upload.fileName()).isEmpty();
        assertThat(upload.fileSize()).isEqualTo(3L);
        assertThat(upload.mimeType()).isEqualTo("application/octet-stream");

        var group = new TeachingClass();
        group.setTeacherId(teacher);
        group.setClassName("视频示例班");
        group.setSemester("秋季");
        group.setStatus("OPEN");
        Long classId = classes.saveAndFlush(group).getId();
        var namedFile = new MockMultipartFile("file", "lesson.mp4", "video/mp4", "video".getBytes(StandardCharsets.UTF_8));
        var saved = controller.uploadAndCreateResource(
                auth, namedFile, classId, null, teacher, "Lesson", "VIDEO", null, false
        ).getData();
        var resource = controller.getResource(auth, saved.getId()).getData();
        assertThat(resource.getClassId()).isEqualTo(classId);
        assertThat(resource.getUploaderId()).isEqualTo(teacher);
        assertThat(resource.getResourceTitle()).isEqualTo("Lesson");
        assertThat(resource.getResourceType()).isEqualTo("VIDEO");
        assertThat(resource.getFileName()).isEqualTo("lesson.mp4");
        assertThat(resource.getMimeType()).isEqualTo("video/mp4");
        assertThat(resource.getPreviewStatus()).isEqualTo("READY");
        assertThat(resource.getDownloadEnabled()).isFalse();
        assertThat(resource.getSortOrder()).isZero();
    }

    @Test
    void missingResourcesAndFileIoFailuresBecomeBusinessExceptions() {
        var emptyUpdate = new UpdateResourceRequest(null, null, null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> controller.updateResource(auth, 404L, emptyUpdate))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.getCode()).isEqualTo(404));
        assertThatThrownBy(() -> controller.deleteResource(auth, 404L))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.getCode()).isEqualTo(404));

        var broken = new MockMultipartFile("file", "broken.txt", "text/plain", new byte[]{1}) {
            @Override public InputStream getInputStream() throws IOException {
                throw new IOException("模拟文件读取失败");
            }
        };
        assertThatThrownBy(() -> controller.uploadFile(broken, auth))
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.getCode()).isEqualTo(500));
    }
}
