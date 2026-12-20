package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.dto.GroundingRequests.Generate;
import com.smartcourse.backend.teaching.dto.GroundingRequests.Query;
import com.smartcourse.backend.teaching.grounding.EvidenceSearch;
import com.smartcourse.backend.teaching.grounding.GroundedPrompts;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/classes/{courseId}/studio/v1/{classId}")
public class GroundingController {
    private final EvidenceSearch search;
    private final GroundedPrompts prompts;

    public GroundingController(EvidenceSearch search, GroundedPrompts prompts) {
        this.search = search;
        this.prompts = prompts;
    }

    @PostMapping("/evidence-search")
    public ApiResponse<EvidenceSearch.Report> search(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody Query query) {
        return ApiResponse.success(search.find(auth, courseId, classId, query));
    }

    @PostMapping("/grounded-prompts")
    public ApiResponse<GroundedPrompts.Result> generate(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody Generate body) {
        return ApiResponse.success(prompts.generate(auth, courseId, classId, body));
    }
}
