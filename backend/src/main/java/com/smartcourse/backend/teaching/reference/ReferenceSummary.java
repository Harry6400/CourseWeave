package com.smartcourse.backend.teaching.reference;

import java.time.LocalDateTime;

public record ReferenceSummary(Long id, Long classId, String className, long graphVersion,
                               int nodeCount, LocalDateTime createdAt) {}
