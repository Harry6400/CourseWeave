package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.service.GraphDraftJobs;
import com.smartcourse.backend.teaching.service.GraphDraftJobs.Status;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/ai/knowledge-graph-draft/jobs")
public class GraphJobController {
    private final GraphDraftJobs jobs;

    public GraphJobController(GraphDraftJobs jobs) { this.jobs = jobs; }

    @PostMapping
    public ApiResponse<Status> prepare(@RequestHeader(value = "Authorization", required = false) String auth,
                                       @RequestParam Long courseId, @RequestParam MultipartFile file,
                                       @RequestParam(required = false) String guidance) {
        return ApiResponse.success(jobs.prepare(auth, courseId, file, guidance));
    }

    @GetMapping
    public ApiResponse<Status> current(@RequestHeader(value = "Authorization", required = false) String auth,
                                       @RequestParam Long courseId) {
        return ApiResponse.success(jobs.current(auth, courseId));
    }

    @GetMapping("/{id}")
    public ApiResponse<Status> get(@RequestHeader(value = "Authorization", required = false) String auth,
                                   @RequestParam Long courseId, @PathVariable String id) {
        return ApiResponse.success(jobs.get(auth, courseId, id));
    }

    @PostMapping("/{id}/start")
    public ApiResponse<Status> start(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @RequestParam Long courseId, @PathVariable String id,
                                     @RequestParam int approvedBatches) {
        return ApiResponse.success(jobs.start(auth, courseId, id, approvedBatches));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Status> cancel(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @RequestParam Long courseId, @PathVariable String id) {
        return ApiResponse.success(jobs.cancel(auth, courseId, id));
    }
}
