package com.smartcourse.backend.teaching.dto;

/** The approved passage a teacher actually chose. The server rechecks every field before use. */
public record ProbeCitation(long resourceId, int revision, long version, long nodeId, int fragmentNumber, String quote) {}
