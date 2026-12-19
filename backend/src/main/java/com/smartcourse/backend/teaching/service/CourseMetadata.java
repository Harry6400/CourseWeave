package com.smartcourse.backend.teaching.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import java.util.LinkedHashMap;
import java.util.Map;

/** Legacy course JSON may carry other modules' fields. Never overwrite unreadable data. */
public final class CourseMetadata {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private CourseMetadata() {}

    public static Map<String, Object> read(TeachingClass item) {
        String json = item.getCourseInfoJson();
        if (json == null || json.isBlank()) return new LinkedHashMap<>();
        try {
            Map<String, Object> result = MAPPER.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {});
            if (result != null) return result;
        } catch (java.io.IOException ignored) {
            // An empty fallback is for display only. Writes must preserve the original data.
        }
        throw new BusinessException(409, "课程资料格式异常，已保留原数据，请先修复再保存");
    }

    public static Map<String, Object> forDisplay(TeachingClass item) {
        try {
            return read(item);
        } catch (BusinessException ex) {
            return new LinkedHashMap<>();
        }
    }
}
