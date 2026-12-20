package com.smartcourse.backend.teaching.library;

import com.smartcourse.backend.common.BusinessException;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LessonSourceUseTest {
    private static final String MARKER = "【AI 拟稿 · 多键】键 · 第 8 版 · 第 2 版 · 第 4 页 · 资料 #11\r\n引文 · 指定匹配键";
    private static String snapshot(String probes, List<?> files, List<?> citations) {
        return LessonContents.encode(Map.of("draft", Map.of("resourceIds", files, "probes", probes, "citations", citations)));
    }

    @Test void onlyExactLegacyHeadersCountAndEachVersionHasOneStrongestReason() {
        var old = snapshot(MARKER, List.of(), List.of());
        assertThat(LessonSourceUse.find(old,11,2)).isEqualTo(LessonSourceUse.Kind.MARKER);
        assertThat(LessonSourceUse.find(old,1,2)).isNull();
        assertThat(LessonSourceUse.find(old,11,8)).isNull();
        for (var text : List.of("资料 #11\n引文 · 个人笔记", MARKER.replace("引文","摘录"), MARKER.split("\r")[0]))
            assertThat(LessonSourceUse.find(snapshot(text,List.of(),List.of()),11,2)).isNull();
        var ref = List.of(Map.of("resourceId",11,"revision",2));
        assertThat(LessonSourceUse.find(snapshot("手改",List.of(),ref),11,2)).isEqualTo(LessonSourceUse.Kind.CITATION);
        assertThat(LessonSourceUse.find(snapshot(MARKER,List.of(11),ref),11,2)).isEqualTo(LessonSourceUse.Kind.ATTACHMENT);
    }

    @Test void damagedHistoricalIdsCannotBecomePositiveMatches() {
        for (var id : List.of("11", 11.6, 0)) {
            assertThatThrownBy(() -> LessonSourceUse.find(snapshot("",List.of(id),List.of()),11,2))
                    .isInstanceOf(BusinessException.class);
            var row = List.of(Map.of("resourceId", id, "revision", 2));
            assertThatThrownBy(() -> LessonSourceUse.find(snapshot("",List.of(),row),11,2))
                    .isInstanceOf(BusinessException.class);
        }
    }
}
