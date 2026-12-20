package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.dto.LessonLibraryRequests.Capture;
import com.smartcourse.backend.teaching.library.LessonLibrary;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/classes/{courseId}/studio/v1/{classId}/library")
public class LessonLibraryController {
    private final LessonLibrary library;

    public LessonLibraryController(LessonLibrary library) {
        this.library = library;
    }

    @GetMapping
    public ApiResponse<LessonLibrary.Shelf> list(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId) {
        return ApiResponse.success(library.list(auth, courseId, classId));
    }

    @GetMapping("/{id}")
    public ApiResponse<LessonLibrary.Preview> preview(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @PathVariable Long id) {
        return ApiResponse.success(library.preview(auth, courseId, classId, id));
    }

    @GetMapping("/materials/{resourceId}")
    public ApiResponse<LessonLibrary.LessonSourceHistory> history(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @PathVariable Long resourceId,
            @RequestParam Long version) {
        return ApiResponse.success(library.history(auth, courseId, classId, resourceId, version));
    }

    @PostMapping
    public ApiResponse<LessonLibrary.Receipt> capture(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestBody Capture body) {
        return ApiResponse.success(library.capture(auth, courseId, classId, body));
    }
}
