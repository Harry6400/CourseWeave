package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.dto.GraphSelection;
import com.smartcourse.backend.teaching.dto.AiCourseCatalogDraft;
import org.springframework.web.bind.annotation.RequestHeader;
import com.smartcourse.backend.teaching.dto.TeachingRequests.KnowledgeExtractRequest;
import com.smartcourse.backend.teaching.entity.AiResult;
import com.smartcourse.backend.teaching.material.ResourceMatching;
import com.smartcourse.backend.teaching.service.AiCourseCatalogService;
import com.smartcourse.backend.teaching.service.GraphImportService;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import com.smartcourse.backend.teaching.service.MaterialJobs;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final ResourceMatching matching;
    private final GraphImportService graphImport;
    private final TeacherCourseAccess access;
    private final MaterialJobs jobs;
    private final AiCourseCatalogService aiCourseCatalogService;

    public AiController(
            ResourceMatching matching,
            GraphImportService graphImport,
            TeacherCourseAccess access,
            AiCourseCatalogService aiCourseCatalogService,
            MaterialJobs jobs
    ) {
        this.matching = matching;
        this.graphImport = graphImport;
        this.access = access;
        this.jobs = jobs;
        this.aiCourseCatalogService = aiCourseCatalogService;
    }

    @PostMapping("/knowledge-extract")
    public ApiResponse<AiResult> extractKnowledge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(required = false) Long courseId, @RequestParam(required = false) Long version,
            @RequestBody KnowledgeExtractRequest request) {
        return ApiResponse.success(jobs.run(() -> matching.extract(auth, courseId, request.resourceId(), version)));
    }

    @PostMapping("/knowledge-graph-draft/local")
    public ApiResponse<GraphImportService.Preview> localGraph(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @RequestParam MultipartFile file) {
        return ApiResponse.success(jobs.run(() -> graphImport.localPreview(auth, courseId, file)));
    }

    @PostMapping("/knowledge-graph-draft")
    public ApiResponse<GraphImportService.Preview> generateKnowledgeGraphDraft(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @RequestParam MultipartFile file,
            @RequestParam(required = false) String guidance
    ) {
        return ApiResponse.success(jobs.run(() -> graphImport.preview(auth, courseId, file, guidance)));
    }

    @PostMapping("/knowledge-graph-draft/{id}/confirm")
    public ApiResponse<Void> confirmGraph(@RequestHeader(value = "Authorization", required = false) String auth,
                                          @RequestParam Long courseId, @PathVariable String id) {
        graphImport.confirm(auth, courseId, id);
        return ApiResponse.success();
    }

    @PostMapping("/knowledge-graph-draft/{id}/confirm-selection")
    public ApiResponse<Void> confirmGraphSelection(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @PathVariable String id, @RequestBody Object body) {
        graphImport.confirmSelected(auth, courseId, id, GraphSelection.from(body));
        return ApiResponse.success();
    }

    @PostMapping("/course-catalog-draft")
    public ApiResponse<AiCourseCatalogDraft> generateCourseCatalogDraft(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @RequestParam MultipartFile file
    ) {
        access.requireTeacher(auth, courseId);
        return ApiResponse.success(jobs.run(() -> aiCourseCatalogService.generateDraft(courseId, file)));
    }

    @GetMapping("/results/{resultId}")
    public ApiResponse<AiResult> getResult(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long resultId, @RequestParam(required = false) Long courseId) {
        return ApiResponse.success(matching.get(auth, courseId, resultId));
    }
}
