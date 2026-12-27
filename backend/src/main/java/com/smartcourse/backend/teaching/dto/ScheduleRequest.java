package com.smartcourse.backend.teaching.dto;

import com.smartcourse.backend.teaching.schedule.ScheduleService.Lesson;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(name = "TeachingScheduleRequest")
public record ScheduleRequest(Long courseId, Long classId, Long version, List<Change> changes, String fingerprint) {
    @Schema(name = "TeachingScheduleChange")
    public record Change(Lesson before, Lesson after) {}
}
