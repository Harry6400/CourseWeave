package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.knowledge.PythonMap;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/knowledge/v1/python-template")
public class PythonMapController {
    private final PythonMap template;
    public PythonMapController(PythonMap template) { this.template=template; }

    @GetMapping
    public ApiResponse<Map<String,Object>> preview(
            @RequestHeader(value="Authorization", required=false) String auth, @RequestParam Long courseId,
            @RequestParam(required=false) String scope) {
        return ApiResponse.success(template.preview(auth, courseId, scope));
    }

    @PostMapping
    public ApiResponse<Void> initialize(@RequestHeader(value="Authorization", required=false) String auth,
                                        @RequestParam Long courseId, @RequestParam Long expectedVersion,
                                        @RequestParam(required=false) String scope) {
        template.initialize(auth, courseId, expectedVersion, scope);
        return ApiResponse.success();
    }
}
