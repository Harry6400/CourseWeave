package com.smartcourse.backend.teaching.dto;

import java.util.Map;

public final class LessonLibraryRequests {
    private LessonLibraryRequests() {}

    /** KEEP leaves the selected lesson in the editor, NEXT also creates a blank lesson. */
    public record Capture(Long revision, String mode, Map<String, Object> content) {}
}
