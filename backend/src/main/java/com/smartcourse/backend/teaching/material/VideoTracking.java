package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.entity.VideoLearningLog;
import java.util.*;

/** Derives an aggregate heatmap from authorized events. Viewing time is not a grade. */
public final class VideoTracking {
    private VideoTracking() {}

    public static Map<String, Object> summarize(CourseResource resource, List<VideoLearningLog> logs) {
        int duration = resolveTrackingDuration(resource, logs);
        boolean knownDuration = valueOrZero(resource.getDurationSeconds()) > 0;
        Map<Long, List<int[]>> watchedRanges = new LinkedHashMap<>();
        int segmentCount = resolveTrackingSegmentCount(duration);
        double segmentLength = duration > 0 ? duration / (double) segmentCount : 30.0;
        List<SegmentStat> segments = new ArrayList<>();
        for (int i = 0; i < segmentCount; i++) {
            int start = (int) Math.round(i * segmentLength);
            int end = i == segmentCount - 1 && duration > 0 ? duration : (int) Math.round((i + 1) * segmentLength);
            segments.add(new SegmentStat(start, Math.max(end, start + 1)));
        }

        Set<Long> learners = new HashSet<>();
        Map<Long, Long> watchedByStudent = new LinkedHashMap<>();
        for (VideoLearningLog log : logs) {
            Long studentId = log.getStudentId();
            if (studentId == null) continue;
            int start = Math.max(0, valueOrZero(log.getPlayStartSecond()));
            int end = Math.max(start, valueOrZero(log.getPlayEndSecond()));
            int watched = Math.max(0, valueOrZero(log.getWatchedSeconds()));
            if (watched == 0 && end > start && !isSeekLike(log)) watched = end - start;
            String action = log.getActionType() == null ? "" : log.getActionType().toUpperCase();

            if (action.contains("SEEK") || action.contains("SKIP")) {
                if (end > start) markSegmentRange(start, end, studentId, segments, "skip");
                continue;
            }
            if (end <= start || start >= duration || watched <= 0) continue;
            learners.add(studentId);
            watchedRanges.computeIfAbsent(studentId, ignored -> new ArrayList<>()).add(new int[]{start, Math.min(end, duration)});
            if (action.contains("REPLAY") || action.contains("REPEAT")) {
                if (end > start) markSegmentRange(start, end, studentId, segments, "replay");
            }

            watchedByStudent.merge(studentId, (long) watched, Long::sum);
            for (SegmentStat segment : segments) {
                int overlap = Math.max(0, Math.min(end, segment.endSecond()) - Math.max(start, segment.startSecond()));
                if (overlap > 0) {
                    segment.addWatch(studentId, overlap);
                }
            }
        }

        detectReplayAndSkipFromTimeline(logs, segments);

        int learnerCount = learners.size();
        long totalWatchedSeconds = watchedByStudent.values().stream().mapToLong(Long::longValue).sum();
        int averageWatchedSeconds = learnerCount > 0 ? Math.round(totalWatchedSeconds / (float) learnerCount) : 0;
        // Replays count towards time, but overlapping playback intervals only cover each second once.
        long covered = 0;
        for (var ranges : watchedRanges.values()) {
            ranges.sort(Comparator.comparingInt(pair -> pair[0]));
            int cursor = 0;
            for (var pair : ranges) {
                covered += Math.max(0, pair[1] - Math.max(cursor, pair[0]));
                cursor = Math.max(cursor, pair[1]);
            }
        }
        int averageCompletionRate = learnerCount > 0 && knownDuration
                ? (int) Math.round(100.0 * covered / duration / learnerCount) : 0;

        List<Map<String, Object>> heatmap = segments.stream()
                .map(segment -> {
                    int normalWatchSeconds = segment.normalWatchSeconds();
                    int replayBySeconds = percentage(segment.extraWatchSeconds(), Math.max(1, normalWatchSeconds));
                    int replayByStudent = percentage(segment.replayedStudents(), Math.max(1, learnerCount));
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("label", formatRange(segment.startSecond(), segment.endSecond()));
                    item.put("startSecond", segment.startSecond());
                    item.put("endSecond", segment.endSecond());
                    item.put("watchIntensity", percentage(segment.watchedStudents(), learnerCount));
                    item.put("replayIntensity", Math.min(100, Math.max(replayBySeconds, replayByStudent)));
                    item.put("skipIntensity", percentage(segment.skippedStudents(), learnerCount));
                    item.put("watchStudents", segment.watchedStudents());
                    item.put("replayEvents", segment.replayEvents());
                    item.put("skipEvents", segment.skipEvents());
                    return item;
                })
                .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("resourceId", resource.getId());
        result.put("durationSeconds", duration);
        result.put("learnerCount", learnerCount);
        result.put("totalWatchedSeconds", totalWatchedSeconds);
        result.put("averageWatchedSeconds", averageWatchedSeconds);
        result.put("averageCompletionRate", averageCompletionRate);
        result.put("coverageAvailable", knownDuration && learnerCount > 0);
        result.put("skippedSegments", topSegments(segments, "skip"));
        result.put("repeatedSegments", topSegments(segments, "replay"));
        result.put("heatmap", heatmap);
        return result;
    }

    private static int resolveTrackingSegmentCount(int duration) {
        if (duration <= 0) return 8;
        int targetSegmentSeconds;
        if (duration <= 180) {
            targetSegmentSeconds = 10;
        } else if (duration <= 600) {
            targetSegmentSeconds = 30;
        } else {
            targetSegmentSeconds = 300;
        }
        return Math.max(1, Math.min(24, (int) Math.ceil(duration / (double) targetSegmentSeconds)));
    }

    private static boolean isSeekLike(VideoLearningLog log) {
        String action = log.getActionType() == null ? "" : log.getActionType().toUpperCase();
        return action.contains("SEEK") || action.contains("SKIP") || action.contains("REPLAY") || action.contains("REPEAT");
    }

    private static void detectReplayAndSkipFromTimeline(List<VideoLearningLog> logs, List<SegmentStat> segments) {
        Map<String, List<VideoLearningLog>> bySession = new LinkedHashMap<>();
        for (VideoLearningLog log : logs) {
            String key = (log.getStudentId() == null ? "0" : log.getStudentId().toString())
                    + ":" + (log.getClientSessionId() == null ? "" : log.getClientSessionId());
            bySession.computeIfAbsent(key, ignored -> new ArrayList<>()).add(log);
        }
        for (List<VideoLearningLog> sessionLogs : bySession.values()) {
            sessionLogs.sort(Comparator.comparing(VideoLearningLog::getEventAt, Comparator.nullsLast(Comparator.naturalOrder())));
            Integer previousEnd = null;
            Long studentId = null;
            for (VideoLearningLog log : sessionLogs) {
                studentId = log.getStudentId();
                if (isSeekLike(log)) {
                    previousEnd = Math.max(previousEnd == null ? 0 : previousEnd, valueOrZero(log.getPlayEndSecond()));
                    continue;
                }
                int start = Math.max(0, valueOrZero(log.getPlayStartSecond()));
                int end = Math.max(start, valueOrZero(log.getPlayEndSecond()));
                if (previousEnd != null) {
                    if (start + 3 < previousEnd) {
                        markSegmentRange(start, previousEnd, studentId, segments, "replay");
                    } else if (start > previousEnd + 15) {
                        markSegmentRange(previousEnd, start, studentId, segments, "skip");
                    }
                }
                previousEnd = Math.max(previousEnd == null ? 0 : previousEnd, end);
            }
        }
    }

    private static List<Map<String, Object>> topSegments(List<SegmentStat> segments, String kind) {
        return segments.stream()
                .filter(segment -> ("skip".equals(kind) ? segment.skipEvents() : segment.replayEvents()) > 0)
                .sorted((a, b) -> Integer.compare(
                        "skip".equals(kind) ? b.skipEvents() : b.replayEvents(),
                        "skip".equals(kind) ? a.skipEvents() : a.replayEvents()
                ))
                .limit(3)
                .map(segment -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("label", formatRange(segment.startSecond(), segment.endSecond()));
                    item.put("intensity", "skip".equals(kind) ? segment.skipEvents() : segment.replayEvents());
                    return item;
                })
                .toList();
    }

    private static void markSegmentRange(int startSecond, int endSecond, Long studentId, List<SegmentStat> segments, String kind) {
        int start = Math.max(0, Math.min(startSecond, endSecond));
        int end = Math.max(start, Math.max(startSecond, endSecond));
        for (SegmentStat segment : segments) {
            int overlap = Math.max(0, Math.min(end, segment.endSecond()) - Math.max(start, segment.startSecond()));
            if (overlap <= 0 && !isPointInSegment(start, segment)) continue;
            if ("skip".equals(kind)) segment.markSkipped(studentId);
            if ("replay".equals(kind)) segment.markReplayed(studentId);
        }
    }
    private static int resolveTrackingDuration(CourseResource resource, List<VideoLearningLog> logs) {
        if (resource.getDurationSeconds() != null && resource.getDurationSeconds() > 0) {
            return resource.getDurationSeconds();
        }
        return logs.stream()
                .map(VideoLearningLog::getPlayEndSecond)
                .filter(second -> second != null && second > 0)
                .mapToInt(Integer::intValue)
                .max()
                .orElse(0);
    }
    private static boolean isPointInSegment(int second, SegmentStat segment) {
        return second >= segment.startSecond() && second < segment.endSecond();
    }

    private static int percentage(int value, int max) {
        if (value <= 0 || max <= 0) return 0;
        return Math.min(100, Math.max(1, Math.round(value * 100.0f / max)));
    }

    private static int valueOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    private static String formatRange(int startSecond, int endSecond) {
        return formatSecond(startSecond) + "-" + formatSecond(endSecond);
    }

    private static String formatSecond(int second) {
        int minute = Math.max(0, second) / 60;
        int sec = Math.max(0, second) % 60;
        return String.format("%02d:%02d", minute, sec);
    }

    private static final class SegmentStat {
        private final int startSecond;
        private final int endSecond;
        private final Map<Long, Integer> watchSecondsByStudent = new LinkedHashMap<>();
        private final Set<Long> skippedStudents = new HashSet<>();
        private final Set<Long> replayedStudents = new HashSet<>();
        private int anonymousWatchEvents;
        private int skipEvents;
        private int replayEvents;

        private SegmentStat(int startSecond, int endSecond) {
            this.startSecond = startSecond;
            this.endSecond = endSecond;
        }

        private int startSecond() {
            return startSecond;
        }

        private int endSecond() {
            return endSecond;
        }

        private int lengthSeconds() {
            return Math.max(1, endSecond - startSecond);
        }

        private void addWatch(Long studentId, int seconds) {
            if (seconds <= 0) return;
            if (studentId == null) {
                anonymousWatchEvents += 1;
                return;
            }
            watchSecondsByStudent.merge(studentId, seconds, Integer::sum);
        }

        private void markSkipped(Long studentId) {
            skipEvents += 1;
            if (studentId != null) skippedStudents.add(studentId);
        }

        private void markReplayed(Long studentId) {
            replayEvents += 1;
            if (studentId != null) replayedStudents.add(studentId);
        }

        private int watchedStudents() {
            return watchSecondsByStudent.size() + anonymousWatchEvents;
        }

        private int skippedStudents() {
            return skippedStudents.size();
        }

        private int replayedStudents() {
            int repeatedBySeconds = (int) watchSecondsByStudent.values().stream()
                    .filter(seconds -> seconds > lengthSeconds())
                    .count();
            return Math.max(replayedStudents.size(), repeatedBySeconds);
        }

        private int normalWatchSeconds() {
            return watchSecondsByStudent.values().stream()
                    .mapToInt(seconds -> Math.min(seconds, lengthSeconds()))
                    .sum();
        }

        private int extraWatchSeconds() {
            return watchSecondsByStudent.values().stream()
                    .mapToInt(seconds -> Math.max(0, seconds - lengthSeconds()))
                    .sum();
        }

        private int skipEvents() {
            return skipEvents;
        }

        private int replayEvents() {
            return Math.max(replayEvents, extraWatchSeconds() / lengthSeconds());
        }
    }
}
