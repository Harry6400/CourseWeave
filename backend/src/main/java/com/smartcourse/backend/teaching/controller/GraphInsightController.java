package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.insight.GraphInsightQuery;
import org.springframework.web.bind.annotation.*;

@RestController
public class GraphInsightController {
    private final GraphInsightQuery query;

    public GraphInsightController(GraphInsightQuery query) {
        this.query = query;
    }

    @GetMapping("/api/knowledge/v1/insights")
    public ApiResponse<GraphInsightQuery.Report> get(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @RequestParam Long classId, @RequestParam Long graphVersion) {
        return ApiResponse.success(query.read(auth, courseId, classId, graphVersion));
    }
}
