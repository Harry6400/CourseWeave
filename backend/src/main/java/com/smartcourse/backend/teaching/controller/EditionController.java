package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.EditionRequests.*;
import com.smartcourse.backend.teaching.material.EditionService;
import com.smartcourse.backend.teaching.material.EditionFiles;
import com.smartcourse.backend.teaching.material.LocalCaptions;
import com.smartcourse.backend.teaching.service.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/resources/v1/editions")
public class EditionController {
    private final EditionService editions;
    private final TeacherCourseAccess access;
    private final ResourceController resources;
    private final LocalCaptions captions;
    private final MaterialJobs jobs;
    private final TransactionTemplate tx;
    private final EditionFiles files;

    public EditionController(EditionService editions, TeacherCourseAccess access, ResourceController resources,
                             LocalCaptions captions, MaterialJobs jobs, TransactionTemplate tx, EditionFiles files) {
        this.files = files;
        this.editions = editions;
        this.access = access;
        this.resources = resources;
        this.captions = captions;
        this.jobs = jobs;
        // Read the edition series after the course lock is acquired, including on repeatable-read databases.
        this.tx = new TransactionTemplate(tx.getTransactionManager(), tx);
        this.tx.setIsolationLevel(TransactionTemplate.ISOLATION_READ_COMMITTED);
    }

    @GetMapping
    public ApiResponse<List<EditionService.Summary>> list(
            @RequestHeader(value="Authorization", required=false) String auth, @RequestParam Long courseId) {
        return ApiResponse.success(editions.list(auth, courseId));
    }

    @GetMapping("/{id}")
    public ApiResponse<EditionService.Detail> get(@RequestHeader(value="Authorization", required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id) {
        return ApiResponse.success(editions.detail(auth, courseId, id));
    }

    @GetMapping("/{id}/citation")
    public ApiResponse<EditionService.Citation> citation(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long id, @ModelAttribute ReadCitation request) {
        return ApiResponse.success(editions.citation(auth, id, request));
    }

    @PostMapping("/{id}/confirm")
    public ApiResponse<EditionService.Detail> confirm(@RequestHeader(value="Authorization", required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id, @RequestBody Check body) {
        return ApiResponse.success(editions.confirm(auth, courseId, id, body.version(), body.positions(), body.purpose()));
    }

    @PostMapping("/{id}/adopt")
    public ApiResponse<List<EditionService.Summary>> adopt(@RequestHeader(value="Authorization", required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id, @RequestBody Adopt body) {
        return ApiResponse.success(editions.adopt(auth, courseId, id, body));
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> edit(@RequestHeader(value="Authorization", required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id, @RequestBody Edit body) {
        tx.executeWithoutResult(status -> {
            var course = access.lockCourse(auth, courseId);
            editions.requireCurrent(auth, courseId, id);
            var prior = editions.detail(auth, courseId, id);
            if (body.metadata() == null || body.metadata().fileUrl() != null || body.metadata().fileName() != null
                    || body.metadata().fileSize() != null || body.metadata().mimeType() != null)
                throw new BusinessException(400, "更换文件请上传新版");
            String title = body.metadata().resourceTitle();
            if (title != null && (title.isBlank() || title.length() > 160))
                throw new BusinessException(400, "请检查资料标题");
            course.requireChapter(body.metadata().catalogNodeId());
            editions.requireNodes(courseId, body.metadata().knowledgeNodeIds());
            String scope = editions.publication(course, body.audience(), body.draft(), prior);
            editions.changeScope(course, id, scope, body);
            resources.editEdition(auth, id, body.metadata());
        });
        return ApiResponse.success();
    }

    private List<MaterialEvidence.Fragment> extract(MultipartFile file, MultipartFile subtitle, boolean transcribe) {
        String name = String.valueOf(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        try {
            if (subtitle != null && !subtitle.isEmpty()) {
                if (subtitle.getSize() > 2000000) throw new BusinessException(413, "字幕文件过大");
                return MaterialEvidence.captions(new String(subtitle.getBytes(), StandardCharsets.UTF_8));
            }
            if (transcribe) return MaterialEvidence.captions(captions.transcribe(file));
            if (!name.matches(".*[.](pptx|docx|pdf|md|txt|py|csv|ipynb)")) return List.of();
            if (file.getSize() > 20L * 1024 * 1024) throw new BusinessException(413, "自动分析仅支持 20 MB 以内文档，可取消分析后上传");
            return MaterialEvidence.parse(name, file.getBytes());
        } catch (IOException ex) { throw new BusinessException(400, "无法读取资料"); }
    }

    /** In-process imports from the original teaching tools retain their existing scope. */
    public ApiResponse<EditionService.Detail> upload(String auth, Long courseId, String resourceTitle, String resourceType,
            Long previousId, Long catalogNodeId, List<Long> audience, List<Long> knowledgeNodeIds, Integer durationSeconds,
            boolean downloadEnabled, boolean analyze, boolean transcribe, MultipartFile file, MultipartFile subtitle) {
        return upload(auth, courseId, resourceTitle, resourceType, previousId, catalogNodeId, null, null, audience,
                knowledgeNodeIds, durationSeconds, downloadEnabled, analyze, transcribe, file, subtitle);
    }

    public ApiResponse<EditionService.Detail> upload(String auth, Long courseId, String resourceTitle, String resourceType,
            Long previousId, Long catalogNodeId, Long previousVersion, Boolean draft, List<Long> audience,
            List<Long> knowledgeNodeIds, Integer durationSeconds, boolean downloadEnabled, boolean analyze,
            boolean transcribe, MultipartFile file, MultipartFile subtitle) {
        return upload(auth, courseId, resourceTitle, resourceType, previousId, catalogNodeId, previousVersion,
                draft, audience, knowledgeNodeIds, durationSeconds, downloadEnabled, analyze, transcribe, file, subtitle,
                null, false);
    }

    @PostMapping
    public ApiResponse<EditionService.Detail> upload(@RequestHeader(value="Authorization", required=false) String auth,
            @RequestParam Long courseId, @RequestParam String resourceTitle, @RequestParam String resourceType,
            @RequestParam(required=false) Long previousId, @RequestParam(required=false) Long catalogNodeId,
            @RequestParam(required=false) Long previousVersion, @RequestParam(required=false) Boolean draft,
            @RequestParam(required=false) List<Long> audience, @RequestParam(required=false) List<Long> knowledgeNodeIds,
            @RequestParam(required=false) Integer durationSeconds, @RequestParam(defaultValue="true") boolean downloadEnabled,
            @RequestParam(defaultValue="true") boolean analyze, @RequestParam(defaultValue="false") boolean transcribe,
            @RequestPart MultipartFile file, @RequestPart(required=false) MultipartFile subtitle,
            @RequestParam(required=false) String seriesVersion, @RequestParam(defaultValue="false") boolean keepScope) {
        Long teacher = access.requireTeacher(auth, courseId);
        if (resourceTitle.isBlank() || resourceTitle.length() > 160 || resourceType.isBlank() || resourceType.length() > 32)
            throw new BusinessException(400,"请检查资料标题与类型");
        if ((transcribe || subtitle != null) && !"VIDEO".equalsIgnoreCase(resourceType))
            throw new BusinessException(400, "只有视频可附带字幕或转写");
        var input = new Upload(courseId, resourceTitle, resourceType, previousId, previousVersion,
                catalogNodeId, audience, knowledgeNodeIds, durationSeconds, downloadEnabled, draft, seriesVersion, keepScope);
        return jobs.run(() -> {
            List<MaterialEvidence.Fragment> fragments = analyze ? extract(file, subtitle, transcribe) : List.of();
            try (var pending = files.stage(file)) {
                var saved = tx.execute(status -> editions.store(auth, teacher, input, file, pending.key(), fragments));
                pending.retain();
                return ApiResponse.success(saved);
            }
        });
    }
}
