package com.smartcourse.backend.teaching.material;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PreviewHandlesTest {
    @Test void expiresAfterIdleTimeAndBindsEachSlotToFileAndViewer() {
        var handles = new PreviewHandles();
        var now = Instant.EPOCH;
        String slot = handles.issue(22, 9, 5, now);
        handles.close(11, 9, slot);
        assertThatThrownBy(() -> handles.require(10, slot, now)).hasMessageContaining("失效");
        assertThat(handles.require(9, slot, now.plusSeconds(600)).version()).isEqualTo(5);
        assertThat(handles.require(9, slot, now.plusSeconds(1100)).viewer()).isEqualTo(22);
        assertThatThrownBy(() -> handles.require(9, slot, now.plusSeconds(2000))).hasMessageContaining("失效");
        for (int i = 0; i < 12; i++) handles.issue(22, i, 7, now.plusSeconds(1101));
        assertThatThrownBy(() -> handles.require(9, slot, now.plusSeconds(1102))).hasMessageContaining("失效");
    }
}
