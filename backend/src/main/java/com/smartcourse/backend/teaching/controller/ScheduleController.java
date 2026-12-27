package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.dto.ScheduleRequest;
import com.smartcourse.backend.teaching.schedule.ScheduleEditor;
import com.smartcourse.backend.teaching.schedule.ScheduleService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/classes/v1/schedule")
public class ScheduleController {
    private final ScheduleService schedules;
    private final ScheduleEditor editor;

    public ScheduleController(ScheduleService schedules, ScheduleEditor editor) {
        this.schedules = schedules;
        this.editor = editor;
    }

    @GetMapping
    public ApiResponse<ScheduleService.Snapshot> read(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(required = false) Long courseId) {
        return ApiResponse.success(schedules.read(auth, courseId));
    }

    @PostMapping("/preview")
    public ApiResponse<ScheduleEditor.Preview> preview(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody ScheduleRequest request) {
        return ApiResponse.success(editor.preview(auth, request));
    }

    @PostMapping("/apply")
    public ApiResponse<ScheduleService.Snapshot> apply(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody ScheduleRequest request) {
        return ApiResponse.success(editor.apply(auth, request));
    }
}
