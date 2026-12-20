package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.StudioRequests.*;
import com.smartcourse.backend.teaching.service.*;
import com.smartcourse.backend.teaching.studio.StudioService;
import com.smartcourse.backend.teaching.studio.LearningEvidence;
import com.smartcourse.backend.teaching.studio.PackageNews;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/classes/{courseId}/studio/v1/{classId}")
public class StudioController {
    private final StudioService service;
    private final MaterialJobs jobs;
    private final AiChatService ai;
    private final GraphTrial trial;
    private final LearningEvidence evidence;

    public StudioController(StudioService service, MaterialJobs jobs, AiChatService ai, GraphTrial trial,
                            LearningEvidence evidence) {
        this.evidence=evidence;
        this.trial=trial;
        this.service=service;
        this.jobs=jobs;
        this.ai=ai;
    }

    @GetMapping
    public ApiResponse<StudioService.Notebook> get(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId) {
        return ApiResponse.success(service.load(auth,courseId,classId));
    }
    @PutMapping
    public ApiResponse<StudioService.Notebook> save(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody Save body) {
        return ApiResponse.success(service.save(auth,courseId,classId,body));
    }
    @PostMapping("/backup/validate")
    public ApiResponse<Void> validate(@RequestHeader(value="Authorization",required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody Save backup) {
        service.validateBackup(auth,courseId,classId,backup);
        return ApiResponse.success();
    }
    @PutMapping("/memory")
    public ApiResponse<StudioService.Notebook> remember(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody Memory body) {
        return ApiResponse.success(service.remember(auth,courseId,classId,body));
    }
    @PostMapping("/handoff")
    public ApiResponse<StudioService.Handoff> handoff(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody Design body) {
        return ApiResponse.success(service.handoff(auth,courseId,classId,body));
    }
    @PostMapping("/evidence")
    public ApiResponse<LearningEvidence.Report> summarize(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody EvidenceQuery body) {
        return ApiResponse.success(evidence.summarize(auth,courseId,classId,body));
    }
    @PostMapping("/prompts")
    public ApiResponse<String> generate(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody Prompt body) {
        return ApiResponse.success(jobs.run(() -> {
            var context = service.promptContext(auth, courseId, classId, body);
            var result = ai.teachingPrompts(context);
            service.promptContext(auth, courseId, classId, body);
            return result;
        }));
    }
    @PostMapping("/trial")
    public ApiResponse<GraphTrial.Pair> trial(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody Trial body) {
        service.load(auth,courseId,classId);
        return ApiResponse.success(jobs.run(() -> trial.compare(PythonCourse.TITLE, body)));
    }

    @GetMapping("/releases")
    public ApiResponse<java.util.List<PackageNews.Release>> releases(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestParam String project) {
        service.load(auth,courseId,classId);
        return ApiResponse.success(jobs.run(() -> PackageNews.recent(project)));
    }

    @PostMapping("/instructions")
    public ApiResponse<java.util.List<MaterialEvidence.Fragment>> extract(@RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestPart MultipartFile file) {
        service.load(auth,courseId,classId);
        if (file.getSize()>20L*1024*1024) throw new BusinessException(413,"指导书超过 20 MB");
        return ApiResponse.success(jobs.run(() -> {
            try { return MaterialEvidence.parse(file.getOriginalFilename(), file.getBytes()); }
            catch (java.io.IOException ex) { throw new BusinessException(400,"指导书读取失败"); }
        }));
    }
}
