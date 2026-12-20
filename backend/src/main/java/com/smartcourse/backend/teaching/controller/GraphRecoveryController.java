package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.knowledge.GraphRemovals;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/knowledge/v1/removals")
public class GraphRecoveryController {
    private final GraphRemovals service;

    public GraphRecoveryController(GraphRemovals service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<GraphRemovals.Page> page(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @RequestParam(required=false) Long before) {
        return ApiResponse.success(service.page(auth, courseId, before));
    }

    @GetMapping("/{id}")
    public ApiResponse<GraphRemovals.Preview> preview(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @PathVariable long id, @RequestParam Long graphVersion) {
        return ApiResponse.success(service.preview(auth,courseId,id,graphVersion));
    }

    @PostMapping("/{id}/restore")
    public ApiResponse<GraphRemovals.Result> restore(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @PathVariable long id, @RequestParam Long graphVersion) {
        return ApiResponse.success(service.restore(auth,courseId,id,graphVersion));
    }
}
