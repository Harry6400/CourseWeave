package com.smartcourse.backend.teaching.dto;

import java.util.List;

/** IDs only. Names, quotations, course ownership and status are resolved by teaching. */
public record KnowledgeReferenceRequest(Long courseId, Long classId, Long graphVersion,
                                        List<Long> knowledgeNodeIds) {}
