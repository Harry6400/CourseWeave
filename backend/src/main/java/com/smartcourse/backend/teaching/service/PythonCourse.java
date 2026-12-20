package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Stable per-teacher identity for this single-course edition. Old numeric IDs remain API aliases. */
public final class PythonCourse {
    public static final String TITLE = "Python编程与数据分析基础";
    private PythonCourse() {}

    public static String normalize(String title) {
        if (title == null) return null;
        return TITLE.equalsIgnoreCase(title.replaceAll("(?U)\\s+", "")) ? TITLE : title;
    }

    public static String require(String title) {
        if (title != null && !title.isBlank() && !TITLE.equals(normalize(title))) {
            throw new BusinessException(400, "当前教学版仅支持《" + TITLE + "》");
        }
        return TITLE;
    }

    public static String key(Long teacherId) {
        return UUID.nameUUIDFromBytes(("courseweave/python-data/" + teacherId).getBytes(StandardCharsets.UTF_8)).toString();
    }
}
