package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.assistant.AssistantService;
import com.smartcourse.backend.teaching.assistant.AssistantService.*;
import com.smartcourse.backend.teaching.assistant.HandoffService;
import com.smartcourse.backend.teaching.dto.AssistantRequests.*;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;

@RestController
@RequestMapping("/api/knowledge/v1/assistant")
public class AssistantController {
    private final AssistantService service;
    private final HandoffService handoff;

    public AssistantController(AssistantService service, HandoffService handoff) {
        this.service=service;
        this.handoff=handoff;
    }

    @ModelAttribute
    void privateResponses(HttpServletResponse response) {
        response.setHeader("Cache-Control","private, no-store");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    ApiResponse<Void> invalidRequest() {
        return ApiResponse.error(400,"请检查草稿格式、编号与版本");
    }

    @PostMapping("/grants")
    public ApiResponse<IssuedGrant> issue(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @RequestBody GrantRequest body) {
        return ApiResponse.success(service.issue(auth, courseId, body));
    }

    @GetMapping("/grants")
    public ApiResponse<List<GrantInfo>> grants(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId) {
        return ApiResponse.success(service.grants(auth, courseId));
    }

    @DeleteMapping("/grants/{id}")
    public ApiResponse<GrantInfo> revoke(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id) {
        return ApiResponse.success(service.revoke(auth, courseId, id));
    }

    @GetMapping("/agent/context")
    public ApiResponse<Map<String,Object>> context(@RequestHeader(value="Authorization",required=false) String auth) {
        return ApiResponse.success(service.context(auth));
    }

    @PostMapping("/agent/drafts")
    public ApiResponse<Receipt> agentCreate(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestBody CreateDraft body) {
        return ApiResponse.success(service.agentCreate(auth, body));
    }

    @GetMapping("/agent/drafts/{id}")
    public ApiResponse<Receipt> status(@RequestHeader(value="Authorization",required=false) String auth,
            @PathVariable Long id) {
        return ApiResponse.success(service.status(auth, id));
    }

    @GetMapping("/drafts")
    public ApiResponse<List<DraftHeader>> list(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @RequestParam(required=false) Long before) {
        return ApiResponse.success(service.list(auth, courseId, before));
    }

    @PostMapping("/drafts")
    public ApiResponse<Receipt> webCreate(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @RequestBody CreateDraft body) {
        return ApiResponse.success(service.webCreate(auth, courseId, body));
    }

    @GetMapping("/drafts/{id}")
    public ApiResponse<FullDraft> detail(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id) {
        return ApiResponse.success(service.detail(auth, courseId, id));
    }

    @GetMapping("/drafts/{id}/approved/{revision}")
    public ApiResponse<HistoricalApproval> approved(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id, @PathVariable long revision) {
        return ApiResponse.success(service.approved(auth, courseId, id, revision));
    }

    @PutMapping("/drafts/{id}")
    public ApiResponse<DraftHeader> review(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id, @RequestBody ReviewDraft body) {
        return ApiResponse.success(service.review(auth, courseId, id, body));
    }

    @GetMapping("/drafts/{id}/handoff")
    public ApiResponse<Object> export(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id, @RequestParam Long revision, @RequestParam(defaultValue="false") boolean brief) {
        return ApiResponse.success(handoff.export(auth, courseId, id, revision, brief));
    }

    @PostMapping("/drafts/{id}/observations")
    public ApiResponse<HandoffService.Observation> receive(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id, @RequestBody Outcome body) {
        return ApiResponse.success(handoff.receive(auth, courseId, id, body));
    }

    @GetMapping("/drafts/{id}/observations")
    public ApiResponse<List<HandoffService.Observation>> observations(@RequestHeader(value="Authorization",required=false) String auth,
            @RequestParam Long courseId, @PathVariable Long id) {
        return ApiResponse.success(handoff.observations(auth, courseId, id));
    }
}
