package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.dto.KnowledgeReferenceRequest;
import com.smartcourse.backend.teaching.reference.ReferenceService;
import com.smartcourse.backend.teaching.reference.ReferenceSummary;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/knowledge/v1/references")
public class KnowledgeReferenceController {
    private final ReferenceService service;

    public KnowledgeReferenceController(ReferenceService service) { this.service = service; }

    @PostMapping("/validate")
    public ApiResponse<ReferenceService.Selection> validate(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody KnowledgeReferenceRequest request) {
        return ApiResponse.success(service.validate(auth, request));
    }

    @PostMapping
    public ApiResponse<ReferenceService.Receipt> confirm(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody KnowledgeReferenceRequest request) {
        return ApiResponse.success(service.confirm(auth, request));
    }

    @GetMapping
    public ApiResponse<List<ReferenceSummary>> history(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @RequestParam(required = false) Long before) {
        return ApiResponse.success(service.history(auth, courseId, before));
    }

    @GetMapping("/{id}")
    public ApiResponse<ReferenceService.Receipt> get(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @PathVariable Long id) {
        return ApiResponse.success(service.get(auth, courseId, id));
    }
}
