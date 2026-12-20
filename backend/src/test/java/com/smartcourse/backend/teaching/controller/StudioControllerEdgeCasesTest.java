package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.StudioRequests.Trial;
import com.smartcourse.backend.teaching.service.AiChatService;
import com.smartcourse.backend.teaching.service.GraphTrial;
import com.smartcourse.backend.teaching.service.MaterialJobs;
import com.smartcourse.backend.teaching.service.PythonCourse;
import com.smartcourse.backend.teaching.studio.LearningEvidence;
import com.smartcourse.backend.teaching.studio.PackageNews;
import com.smartcourse.backend.teaching.studio.StudioService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudioControllerEdgeCasesTest {
    private static final String AUTH = "Bearer user-934";
    private static final long MAX_BYTES = 20L * 1024 * 1024;
    private final StudioService studio = mock(StudioService.class);
    private final GraphTrial trial = mock(GraphTrial.class);
    private final StudioController controller = new StudioController(studio, new MaterialJobs(1),
            mock(AiChatService.class), trial, mock(LearningEvidence.class));

    @Test
    void trialRequiresClassAccessBeforeSendingEitherTeachingPreference() {
        var body = new Trial("多键连接", "强调读表", "强调连接键");
        var pair = new GraphTrial.Pair("读表", "连接键");
        var denied = new BusinessException(403, "无权访问该班");
        when(studio.load(AUTH, 1L, 3L)).thenThrow(denied);
        when(trial.compare(PythonCourse.TITLE, body)).thenReturn(pair);
        assertThatThrownBy(() -> controller.trial(AUTH, 1L, 3L, body)).isSameAs(denied);
        verifyNoInteractions(trial);
        assertThat(controller.trial(AUTH, 1L, 2L, body).getData()).isEqualTo(pair);
        verify(studio).load(AUTH, 1L, 2L);
    }

    @Test
    void releasesCannotContactTheFeedBeforeClassAccessIsChecked() {
        var denied = new BusinessException(403, "无权访问该班");
        when(studio.load(AUTH, 1L, 3L)).thenThrow(denied);
        var release = new PackageNews.Release("pandas demo", "https://pypi.org/project/pandas/demo/", "2026-01-01");
        try (var feed = mockStatic(PackageNews.class)) {
            feed.when(() -> PackageNews.recent("pandas")).thenReturn(List.of(release));
            assertThatThrownBy(() -> controller.releases(AUTH, 1L, 3L, "pandas")).isSameAs(denied);
            feed.verifyNoInteractions();
            assertThat(controller.releases(AUTH, 1L, 2L, "pandas").getData()).containsExactly(release);
            verify(studio).load(AUTH, 1L, 2L);
        }
    }

    @Test
    void instructionsRequireClassAccessBeforeInspectingEvenFileMetadata() {
        var denied = new BusinessException(403, "无权访问该班");
        when(studio.load(AUTH, 1L, 2L)).thenThrow(denied);
        var file = mock(MultipartFile.class);
        assertThatThrownBy(() -> controller.extract(AUTH, 1L, 2L, file)).isSameAs(denied);
        verifyNoInteractions(file);
    }

    @Test
    void oversizedInstructionsAreRejectedBeforeReadingTheBody() throws IOException {
        var file = mock(MultipartFile.class);
        when(file.getSize()).thenReturn(MAX_BYTES + 1);
        assertThatThrownBy(() -> controller.extract(AUTH, 1L, 2L, file))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(413));
        verify(file, never()).getBytes();
        verify(file, never()).getInputStream();
    }

    @Test
    void exactLimitAllowsReadingAndAnIoErrorReleasesTheOnlyParsingSlot() throws IOException {
        var broken = mock(MultipartFile.class);
        when(broken.getSize()).thenReturn(MAX_BYTES);
        when(broken.getOriginalFilename()).thenReturn("lesson.py");
        when(broken.getBytes()).thenThrow(new IOException("private path"));
        assertThatThrownBy(() -> controller.extract(AUTH, 1L, 2L, broken))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(400))
                .hasMessage("指导书读取失败");

        var valid = new MockMultipartFile("file", "lesson.py", "text/plain",
                "print('demo')".getBytes(StandardCharsets.UTF_8));
        var parts = controller.extract(AUTH, 1L, 2L, valid).getData();
        assertThat(parts).singleElement().satisfies(part -> {
            assertThat(part.number()).isOne();
            assertThat(part.text()).isEqualTo("print('demo')");
        });
    }
}
