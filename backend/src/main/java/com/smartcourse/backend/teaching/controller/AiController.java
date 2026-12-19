package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.teaching.dto.TeachingRequests.GraphSelection;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiCourseCatalogDraft;
import org.springframework.web.bind.annotation.RequestHeader;
import com.smartcourse.backend.teaching.dto.TeachingRequests.KnowledgeExtractRequest;
import com.smartcourse.backend.teaching.entity.AiResult;
import com.smartcourse.backend.teaching.repository.AiResultRepository;
import com.smartcourse.backend.teaching.service.AiCourseCatalogService;
import com.smartcourse.backend.teaching.service.GraphImportService;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import com.smartcourse.backend.teaching.service.RosterAccess;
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

    private final AiResultRepository aiResultRepository;
    private final GraphImportService graphImport;
    private final TeacherCourseAccess access;
    private final RosterAccess roster;
    private final AiCourseCatalogService aiCourseCatalogService;

    public AiController(
            AiResultRepository aiResultRepository,
            GraphImportService graphImport,
            TeacherCourseAccess access, RosterAccess roster,
            AiCourseCatalogService aiCourseCatalogService
    ) {
        this.aiResultRepository = aiResultRepository;
        this.graphImport = graphImport;
        this.access = access;
        this.roster = roster;
        this.aiCourseCatalogService = aiCourseCatalogService;
    }

    @PostMapping("/knowledge-extract")
    public ApiResponse<AiResult> extractKnowledge(@RequestBody KnowledgeExtractRequest request) {
        throw new BusinessException(501, "资源正文打标尚未开放，请使用手工关联或关键词匹配");
    }

    @PostMapping("/knowledge-graph-draft")
    public ApiResponse<GraphImportService.Preview> generateKnowledgeGraphDraft(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @RequestParam MultipartFile file,
            @RequestParam(defaultValue = "false") boolean append
    ) {
        return ApiResponse.success(graphImport.preview(auth, courseId, file, append));
    }

    @PostMapping("/knowledge-graph-draft/{id}/confirm")
    public ApiResponse<Void> confirmGraph(@RequestHeader(value = "Authorization", required = false) String auth,
                                          @RequestParam Long courseId, @PathVariable String id,
                                          @RequestBody(required = false) GraphSelection selection) {
        if (selection != null && selection.nodeCodes() == null) {
            throw new BusinessException(400, "请选择要导入的知识点");
        }
        graphImport.confirm(auth, courseId, id, selection == null ? null : selection.nodeCodes());
        return ApiResponse.success();
    }

    @PostMapping("/course-catalog-draft")
    public ApiResponse<AiCourseCatalogDraft> generateCourseCatalogDraft(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @RequestParam MultipartFile file
    ) {
        access.requireTeacher(auth, courseId);
        return ApiResponse.success(aiCourseCatalogService.generateDraft(courseId, file));
    }

    @GetMapping("/results/{resultId}")
    public ApiResponse<AiResult> getResult(@PathVariable Long resultId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        Long teacherId = roster.requireTeacher(auth);
        AiResult result = aiResultRepository.findById(resultId).filter(r -> r.getClassId() != null)
                .orElseThrow(() -> new BusinessException(404, "AI 结果不存在或未关联教学班"));
        roster.ownedClass(teacherId, result.getClassId(), false);
        return ApiResponse.success(result);
    }
}
