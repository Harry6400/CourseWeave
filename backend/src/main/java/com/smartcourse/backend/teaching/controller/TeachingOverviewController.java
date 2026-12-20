package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.insight.TeachingOverview;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TeachingOverviewController {
    private final TeachingOverview overview;

    public TeachingOverviewController(TeachingOverview overview) {
        this.overview = overview;
    }

    @GetMapping("/api/knowledge/v1/overview")
    public ApiResponse<TeachingOverview.Summary> load(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return ApiResponse.success(overview.read(auth));
    }

    @GetMapping("/api/knowledge/v1/overview/all")
    public ApiResponse<TeachingOverview.AllCourses> all(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return ApiResponse.success(overview.all(auth));
    }
}
