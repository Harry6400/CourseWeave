package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.dto.PythonAdditions.*;
import com.smartcourse.backend.teaching.knowledge.PythonAdditionService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/knowledge/v1/python-template")
public class PythonAdditionsController {
    private final PythonAdditionService service;

    public PythonAdditionsController(PythonAdditionService service) {
        this.service = service;
    }

    @PostMapping("/preview-additions")
    public ApiResponse<Preview> preview(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @RequestBody Selection request) {
        return ApiResponse.success(service.preview(auth, request));
    }

    @PostMapping("/confirm-additions")
    public ApiResponse<Receipt> confirm(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @RequestBody Confirmation request) {
        return ApiResponse.success(service.confirm(auth, request));
    }
}
