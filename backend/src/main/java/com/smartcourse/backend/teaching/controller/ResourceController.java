package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.teaching.dto.TeachingRequests.ReuseRequest;
import com.smartcourse.backend.controller.RequestMaps;
import com.smartcourse.backend.teaching.service.*;
import org.springframework.transaction.annotation.Transactional;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.PageResult;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateVideoLogRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.FileUploadResponse;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateResourceRequest;
import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.entity.VideoLearningLog;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.repository.VideoLearningLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

@RestController
public class ResourceController {
    private final KnowledgeLinkService links;
    private final ResourceQueryService queries;
    private final ResourceEvidenceService evidence;
    private final RosterAccess roster;

    private Long lockTeachingScope(String auth, Long classId) {
        var teacher = roster.requireTeacher(auth);
        teachingClassRepository.lockCourseOwner(teacher)
                .orElseThrow(() -> new BusinessException(403, "当前账号不可用"));
        var courseId = teachingClassRepository.courseIdOf(roster.ownedClass(teacher, classId, false));
        roster.ownedClass(teacher, courseId, true);
        if (!courseId.equals(classId)) roster.ownedClass(teacher, classId, true);
        return courseId;
    }

    @PostMapping("/api/resources/mentions")
    public ApiResponse<List<ResourceEvidenceService.Mention>> mentions(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @RequestParam MultipartFile file) {
        var root = roster.ownedClass(roster.requireTeacher(auth), courseId, false);
        if (!courseId.equals(teachingClassRepository.courseIdOf(root))) throw new BusinessException(400, "请指定课程");
        return ApiResponse.success(evidence.find(courseId, file));
    }


    private final CourseResourceRepository courseResourceRepository;
    private final VideoLearningLogRepository videoLearningLogRepository;
    private final TeachingClassRepository teachingClassRepository;
    private final UserRepository userRepository;
    private final ClassStudentRepository classStudentRepository;

    @Value("${file.upload-dir:uploads}")
    private String uploadDir;

    public ResourceController(CourseResourceRepository files, VideoLearningLogRepository logs,
                              TeachingClassRepository classes, UserRepository users, ClassStudentRepository students,
                              KnowledgeLinkService links, ResourceQueryService queries,
                              ResourceEvidenceService evidence, RosterAccess roster) {
        this.courseResourceRepository = files;
        this.videoLearningLogRepository = logs;
        this.teachingClassRepository = classes;
        this.userRepository = users;
        this.classStudentRepository = students;
        this.links = links;
        this.queries = queries;
        this.evidence = evidence;
        this.roster = roster;
    }

    @Transactional
    @Operation(summary = "创建课程资源", description = "使用 multipart/form-data 上传资源文件，Swagger UI 会显示文件选择控件。")
    @PostMapping(value = "/api/resources", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<CourseResource> createTeachingResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Parameter(description = "班级 ID", required = true) @RequestParam Long classId,
            @Parameter(description = "所属课程目录节点 ID，空表示不指定目录，资源仍归所选班级") @RequestParam(required = false) Long catalogNodeId,
            @Parameter(description = "兼容旧客户端，实际使用登录用户 ID", required = true) @RequestParam Long uploaderId,
            @Parameter(description = "资源标题", required = true) @RequestParam String resourceTitle,
            @Parameter(description = "资源类型 VIDEO、PDF、PPT、DOC、IMAGE、CODE、LINK", required = true) @RequestParam String resourceType,
            @Parameter(description = "视频时长，单位秒") @RequestParam(required = false) Integer durationSeconds,
            @Parameter(description = "关联知识点 ID 列表，可重复传参") @RequestParam(required = false) List<Long> knowledgeNodeIds,
            @Parameter(description = "是否允许下载") @RequestParam(required = false) Boolean downloadEnabled,
            @RequestParam(required = false) String linkUrl,
            @RequestPart(value = "file", required = false) MultipartFile file
    ) {
        var courseId = lockTeachingScope(authorization, classId);
        if (!"OPEN".equals(roster.ownedClass(parseUserId(authorization), classId, false).getStatus()))
            throw new BusinessException(409, "已归档班级不可新增资源");
        links.validateCatalog(courseId, catalogNodeId);
        var ids = links.validateNodes(courseId, knowledgeNodeIds, false);
        if (resourceTitle.isBlank() || resourceTitle.strip().length() > 160) throw new BusinessException(400, "资源标题应为 1 至 160 字");
        if ("LINK".equals(resourceType)) {
            if (file != null) throw new BusinessException(400, "外部链接不能附带文件");
            String host;
            try {
                var uri = URI.create(linkUrl == null ? "" : linkUrl.strip());
                host = uri.getHost();
                if (host == null || uri.getUserInfo() != null || uri.toString().length() > 500
                        || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme())))
                    throw new IllegalArgumentException();
            } catch (IllegalArgumentException error) {
                throw new BusinessException(400, "请填写有效的 HTTP 或 HTTPS 链接");
            }
            CourseResource item = new CourseResource();
            item.setClassId(classId);
            item.setCatalogNodeId(catalogNodeId);
            item.setUploaderId(parseUserId(authorization));
            item.setResourceTitle(resourceTitle.strip());
            item.setResourceType("LINK");
            item.setFileUrl(linkUrl.strip());
            item.setFileName(host);
            item.setKnowledgeNodeIdsJson(RequestMaps.json(ids));
            item.setPreviewStatus("READY");
            item.setDownloadEnabled(true);
            item.setSortOrder(0);
            return ApiResponse.success(courseResourceRepository.save(item));
        }
        if (file == null) throw new BusinessException(400, "请选择资源文件");
        if (!Set.of("VIDEO", "PDF", "PPT", "DOC", "WORD", "IMAGE", "CODE").contains(resourceType))
            throw new BusinessException(400, "资源类型无效");
        if (durationSeconds != null && durationSeconds < 0) throw new BusinessException(400, "时长无效");
        return saveUploadedResource(classId, catalogNodeId, parseUserId(authorization), resourceTitle.strip(),
                resourceType, durationSeconds, ids, downloadEnabled, file);
    }

    private ApiResponse<CourseResource> saveUploadedResource(
            Long classId,
            Long catalogNodeId,
            Long uploaderId,
            String resourceTitle,
            String resourceType,
            Integer durationSeconds,
            List<Long> knowledgeNodeIds,
            Boolean downloadEnabled,
            MultipartFile file
    ) {
        StoredFile storedFile = storeFile(file);
        CourseResource resource = new CourseResource();
        resource.setClassId(classId);
        resource.setCatalogNodeId(catalogNodeId);
        resource.setUploaderId(uploaderId);
        resource.setResourceTitle(resourceTitle);
        resource.setResourceType(resourceType);
        resource.setFileUrl(storedFile.fileUrl());
        resource.setFileName(storedFile.fileName());
        resource.setFileSize(storedFile.fileSize());
        resource.setMimeType(storedFile.mimeType());
        resource.setDurationSeconds(durationSeconds);
        resource.setKnowledgeNodeIdsJson(RequestMaps.json(knowledgeNodeIds));
        resource.setPreviewStatus("READY");
        resource.setDownloadEnabled(!Boolean.FALSE.equals(downloadEnabled));
        resource.setSortOrder(0);
        return ApiResponse.success(courseResourceRepository.save(resource));
    }

    /** Keep the immutable file. Each class gets its own independently editable binding and viewing log. */
    @Transactional
    @PostMapping("/api/resources/{resourceId}/reuse")
    public ApiResponse<CourseResource> reuse(@RequestHeader(value = "Authorization", required = false) String auth,
                                             @PathVariable Long resourceId, @RequestBody ReuseRequest request) {
        var teacher = roster.requireTeacher(auth);
        Long target = request.targetClassId();
        Long course = lockTeachingScope(auth, target);
        var source = findTeacherResource(resourceId, teacher);
        if (source.getClassId() == null || target.equals(source.getClassId()) || !course.equals(links.courseOf(source.getClassId())))
            throw new BusinessException(400, "只能复用本人同一课程其他教学班的文件");
        if (!"OPEN".equals(roster.ownedClass(teacher, target, false).getStatus()))
            throw new BusinessException(409, "请选择已开放的教学班");
        if (request.updatedAt() == null || !request.updatedAt().equals(source.getUpdatedAt()))
            throw new BusinessException(409, "来源资料已变化，请刷新后核对");
        Path path = resolveLocalUploadPath(source.getFileUrl());
        if ("LINK".equals(source.getResourceType()) || source.getFileUrl() == null || !source.getFileUrl().startsWith("/uploads/")
                || path == null || !Files.isRegularFile(path))
            throw new BusinessException(400, "只能复用仍可读取的本地资料文件");
        links.validateCatalog(course, source.getCatalogNodeId());
        var ids = links.confirmedResourcePoints(course, source);
        if (request.knowledgeNodeId() == null || !ids.contains(request.knowledgeNodeId()))
            throw new BusinessException(409, "请重新核对该资料的知识点");
        if (courseResourceRepository.existsByClassIdAndFileUrlAndDeletedFalse(target, source.getFileUrl()))
            throw new BusinessException(409, "该班已有此文件，请直接核对已有资料的知识点");

        var copy = new CourseResource();
        copy.setClassId(target);
        copy.setUploaderId(teacher);
        copy.setCatalogNodeId(source.getCatalogNodeId());
        copy.setResourceTitle(source.getResourceTitle());
        copy.setResourceType(source.getResourceType());
        copy.setFileUrl(source.getFileUrl());
        copy.setFileName(source.getFileName());
        copy.setFileSize(source.getFileSize());
        copy.setMimeType(source.getMimeType());
        copy.setPreviewStatus(source.getPreviewStatus());
        copy.setDurationSeconds(source.getDurationSeconds());
        copy.setDownloadEnabled(source.getDownloadEnabled());
        copy.setKnowledgeNodeIdsJson(RequestMaps.json(ids));
        copy.setSortOrder(0);
        return ApiResponse.success(courseResourceRepository.save(copy));
    }

    @GetMapping("/api/resources")
    @Transactional(readOnly = true)
    public ApiResponse<PageResult<CourseResource>> pageResources(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false) Long classId, @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) Long catalogNodeId,
            @RequestParam(required = false) String resourceType, @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int pageSize) {
        var user = parseUserId(authorization);
        var result = queries.page(user, accessibleClassIds(user), courseId, classId, catalogNodeId, resourceType, keyword, page, pageSize);
        result.getRecords().forEach(this::fillDisplayNames);
        return ApiResponse.success(result);
    }

    @GetMapping("/api/resources/{resourceId}")
    public ApiResponse<CourseResource> getResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long resourceId
    ) {
        var file = findAuthorizedResource(resourceId, parseUserId(authorization));
        fillDisplayNames(file);
        return ApiResponse.success(file);
    }


    @GetMapping("/api/resources/{resourceId}/preview")
    public ApiResponse<Map<String, Object>> previewResource(@PathVariable Long resourceId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        CourseResource resource = findAuthorizedResource(resourceId, parseUserId(auth));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("resourceId", resource.getId());
        result.put("title", resource.getResourceTitle());
        result.put("fileName", resource.getFileName());
        result.put("resourceType", resource.getResourceType());

        Path localPath = resolveLocalUploadPath(resource.getFileUrl());
        if (localPath == null || !Files.exists(localPath)) {
            result.put("previewType", "UNAVAILABLE");
            result.put("message", "未找到可预览的本地文件，请下载查看");
            return ApiResponse.success(result);
        }

        String fileName = lowerText(resource.getFileName() + " " + resource.getFileUrl());
        try {
            if (fileName.endsWith(".docx")) {
                result.put("previewType", "DOCX");
                result.put("paragraphs", extractDocxParagraphs(localPath));
            } else if (fileName.endsWith(".pptx")) {
                result.put("previewType", "PPTX");
                result.put("slides", extractPptxSlides(localPath));
            } else if (fileName.endsWith(".doc") || fileName.endsWith(".ppt")) {
                result.put("previewType", "LEGACY_OFFICE");
                result.put("message", "旧版 .doc/.ppt 为二进制格式，当前在线预览支持 .docx/.pptx，请下载或另存为新版格式后上传");
            } else {
                result.put("previewType", "UNSUPPORTED");
                result.put("message", "当前文件类型无需转换预览或暂不支持转换");
            }
        } catch (Exception exception) {
            result.put("previewType", "FAILED");
            result.put("message", "文件预览生成失败，请下载查看");
        }
        return ApiResponse.success(result);
    }
    @PostMapping(value = "/api/files/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<FileUploadResponse> uploadFile(@RequestParam("file") MultipartFile file,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        roster.requireTeacher(auth);
        StoredFile storedFile = storeFile(file);
        return ApiResponse.success(new FileUploadResponse(
                storedFile.fileUrl(),
                storedFile.fileName(),
                storedFile.fileSize(),
                storedFile.mimeType()
        ));
    }

    @Transactional
    @PostMapping(value = "/api/resources/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<CourseResource> uploadAndCreateResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam("file") MultipartFile file,
            @RequestParam Long classId,
            @RequestParam(required = false) Long catalogNodeId,
            @RequestParam Long uploaderId,
            @RequestParam String resourceTitle,
            @RequestParam String resourceType,
            @Parameter(description = "视频时长，单位秒") @RequestParam(required = false) Integer durationSeconds,
            @RequestParam(defaultValue = "true") Boolean downloadEnabled
    ) {
        return createTeachingResource(authorization, classId, catalogNodeId, uploaderId, resourceTitle, resourceType,
                durationSeconds, List.of(), downloadEnabled, null, file);
    }

    @PostMapping("/api/video-logs")
    public ApiResponse<VideoLearningLog> createResourceVideoLog(@RequestBody CreateVideoLogRequest request,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        var actor = roster.requireRole(auth, "STUDENT");
        if (request == null || request.resourceId() == null || request.studentId() == null) {
            throw new BusinessException(400, "日志参数不完整");
        }
        if (!actor.equals(request.studentId())) throw new BusinessException(403, "只能记录本人播放行为");
        CourseResource resource = findAuthorizedResource(request.resourceId(), actor);
        if (!"VIDEO".equalsIgnoreCase(resource.getResourceType())) {
            throw new BusinessException(400, "只有视频资源可以记录学习日志");
        }

        int start = Math.max(0, valueOrZero(request.playStartSecond()));
        int end = Math.max(start, valueOrZero(request.playEndSecond()));
        int watched = Math.max(0, valueOrZero(request.watchedSeconds()));
        if (resource.getDurationSeconds() != null && resource.getDurationSeconds() > 0 && end > resource.getDurationSeconds())
            throw new BusinessException(400, "记录超出视频时长");
        var action = normalizeResourceAction(request.actionType());
        if (action.length() > 32) throw new BusinessException(400, "播放行为名称过长");
        if (action.contains("SEEK") || action.contains("SKIP")) watched = 0;
        else if (watched == 0 && end > start) {
            watched = end - start;
        }

        VideoLearningLog log = new VideoLearningLog();
        log.setResourceId(resource.getId());
        log.setVideoId(resourceLogVideoId(resource.getId()));
        log.setStudentId(request.studentId());
        log.setPlayStartSecond(start);
        log.setPlayEndSecond(end);
        log.setWatchedSeconds(watched);
        log.setActionType(normalizeResourceAction(request.actionType()));
        log.setClientSessionId(request.clientSessionId());
        log.setEventAt(LocalDateTime.now());
        return ApiResponse.success(videoLearningLogRepository.save(log));
    }

    @GetMapping("/api/resources/{resourceId}/tracking")
    public ApiResponse<Map<String, Object>> getResourceTracking(@PathVariable Long resourceId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        CourseResource resource = findTeacherResource(resourceId, roster.requireTeacher(auth));
        List<VideoLearningLog> logs = "VIDEO".equalsIgnoreCase(resource.getResourceType())
                ? videoLearningLogRepository.findByVideoId(resourceLogVideoId(resourceId)).stream().filter(l -> !l.getDeleted()
                        && resourceId.equals(l.getResourceId())).toList()
                : List.of();
        return ApiResponse.success(buildResourceTracking(resource, logs));
    }

    private Map<String, Object> buildResourceTracking(CourseResource resource, List<VideoLearningLog> logs) {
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
        Map<Long, Integer> watchedByStudent = new LinkedHashMap<>();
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

            if (studentId != null) {
                watchedByStudent.merge(studentId, watched, Integer::sum);
            }
            for (SegmentStat segment : segments) {
                int overlap = Math.max(0, Math.min(end, segment.endSecond()) - Math.max(start, segment.startSecond()));
                if (overlap > 0) {
                    segment.addWatch(studentId, overlap);
                }
            }
        }


        int learnerCount = learners.size();
        int totalWatchedSeconds = watchedByStudent.values().stream().mapToInt(Integer::intValue).sum();
        int averageWatchedSeconds = learnerCount > 0 ? Math.round(totalWatchedSeconds / (float) learnerCount) : 0;
        // Replay contributes to viewing time, but each second contributes to coverage only once.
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

    private int resolveTrackingSegmentCount(int duration) {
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

    private boolean isSeekLike(VideoLearningLog log) {
        String action = log.getActionType() == null ? "" : log.getActionType().toUpperCase();
        return action.contains("SEEK") || action.contains("SKIP") || action.contains("REPLAY") || action.contains("REPEAT");
    }

    private List<Map<String, Object>> topSegments(List<SegmentStat> segments, String kind) {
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

    private void markSegmentRange(int startSecond, int endSecond, Long studentId, List<SegmentStat> segments, String kind) {
        int start = Math.max(0, Math.min(startSecond, endSecond));
        int end = Math.max(start, Math.max(startSecond, endSecond));
        for (SegmentStat segment : segments) {
            int overlap = Math.max(0, Math.min(end, segment.endSecond()) - Math.max(start, segment.startSecond()));
            if (overlap <= 0 && !isPointInSegment(start, segment)) continue;
            if ("skip".equals(kind)) segment.markSkipped(studentId);
            if ("replay".equals(kind)) segment.markReplayed(studentId);
        }
    }
    private int resolveTrackingDuration(CourseResource resource, List<VideoLearningLog> logs) {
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
    private Long resourceLogVideoId(Long resourceId) {
        return -Math.abs(resourceId);
    }

    private String normalizeResourceAction(String actionType) {
        String action = actionType == null || actionType.isBlank() ? "PLAY" : actionType.trim().toUpperCase();
        return action.startsWith("RESOURCE_") ? action : "RESOURCE_" + action;
    }

    private boolean isPointInSegment(int second, SegmentStat segment) {
        return second >= segment.startSecond() && second < segment.endSecond();
    }

    private int percentage(int value, int max) {
        if (value <= 0 || max <= 0) return 0;
        return Math.min(100, Math.max(1, Math.round(value * 100.0f / max)));
    }

    private int valueOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    private String formatRange(int startSecond, int endSecond) {
        return formatSecond(startSecond) + "-" + formatSecond(endSecond);
    }

    private String formatSecond(int second) {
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

    private StoredFile storeFile(MultipartFile file) {
        if (file.isEmpty()) {
            throw new BusinessException(400, "文件不能为空");
        }

        try {
            String originalFilename = file.getOriginalFilename();
            String extension = "";
            if (originalFilename != null && originalFilename.contains(".")) {
                extension = originalFilename.substring(originalFilename.lastIndexOf("."));
                if (!extension.matches("[.][A-Za-z0-9]{1,15}")) extension = "";
                if (Set.of(".html", ".htm", ".xhtml", ".js", ".mjs", ".svg", ".xml", ".shtml")
                        .contains(extension.toLowerCase(java.util.Locale.ROOT)))
                    throw new BusinessException(400, "网页或脚本请压缩后作为附件上传");
            }
            String datePath = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy/MM"));
            String newFilename = UUID.randomUUID().toString().replace("-", "") + extension;

            Path uploadPath = Paths.get(uploadDir, datePath).toAbsolutePath();
            Files.createDirectories(uploadPath);
            Path filePath = uploadPath.resolve(newFilename);
            try (var input = file.getInputStream()) {
                Files.copy(input, filePath);
            }
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override public void afterCompletion(int status) {
                                if (status == STATUS_ROLLED_BACK) {
                                    try { Files.deleteIfExists(filePath); }
                                    catch (IOException error) { org.slf4j.LoggerFactory.getLogger(ResourceController.class).warn("清理失败上传文件时出错", error); }
                                }
                            }
                        });
            }

            String fileUrl = "/uploads/" + datePath + "/" + newFilename;
            return new StoredFile(
                    fileUrl,
                    originalFilename != null ? originalFilename : "",
                    file.getSize(),
                    file.getContentType() != null ? file.getContentType() : "application/octet-stream"
            );
        } catch (IOException e) {
            throw new BusinessException(500, "文件上传失败，请检查存储目录");
        }
    }


    private List<String> extractDocxParagraphs(Path filePath) throws Exception {
        byte[] xml = readZipEntry(filePath, "word/document.xml");
        if (xml.length == 0) return List.of();
        Document document = parseXml(xml);
        NodeList paragraphs = document.getElementsByTagName("w:p");
        List<String> result = new ArrayList<>();
        for (int i = 0; i < paragraphs.getLength(); i++) {
            String text = collectTagText((Element) paragraphs.item(i), "w:t");
            if (!text.isBlank()) result.add(text);
        }
        if (result.isEmpty()) {
            String fallback = collectTagText(document.getDocumentElement(), "w:t");
            if (!fallback.isBlank()) result.add(fallback);
        }
        return result.stream().limit(300).toList();
    }

    private List<Map<String, Object>> extractPptxSlides(Path filePath) throws Exception {
        List<String> slideNames = listZipEntries(filePath, "ppt/slides/slide", ".xml");
        slideNames.sort(Comparator.comparingInt(this::slideNumber));
        List<Map<String, Object>> slides = new ArrayList<>();
        for (String entryName : slideNames) {
            byte[] xml = readZipEntry(filePath, entryName);
            if (xml.length == 0) continue;
            Document document = parseXml(xml);
            NodeList textNodes = document.getElementsByTagName("a:t");
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < textNodes.getLength(); i++) {
                String line = textNodes.item(i).getTextContent().trim();
                if (!line.isBlank()) lines.add(line);
            }
            int number = slideNumber(entryName);
            Map<String, Object> slide = new LinkedHashMap<>();
            slide.put("number", number);
            slide.put("title", lines.isEmpty() ? "第 " + number + " 页" : lines.get(0));
            slide.put("lines", lines.stream().limit(80).toList());
            slides.add(slide);
        }
        return slides.stream().limit(120).toList();
    }

    private Document parseXml(byte[] xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    private String collectTagText(Element element, String tagName) {
        NodeList nodes = element.getElementsByTagName(tagName);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < nodes.getLength(); i++) {
            builder.append(nodes.item(i).getTextContent());
        }
        return builder.toString().trim();
    }

    private byte[] readZipEntry(Path filePath, String targetEntry) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(filePath))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && targetEntry.equals(entry.getName())) {
                    byte[] data = zip.readNBytes(8 * 1024 * 1024 + 1);
                    if (data.length > 8 * 1024 * 1024) throw new IOException("预览内容过大");
                    return data;
                }
            }
        }
        return new byte[0];
    }

    private List<String> listZipEntries(Path filePath, String prefix, String suffix) throws IOException {
        List<String> entries = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(filePath))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (!entry.isDirectory() && name.startsWith(prefix) && name.endsWith(suffix)) {
                    entries.add(name);
                }
            }
        }
        return entries;
    }

    private int slideNumber(String entryName) {
        String digits = entryName.replaceAll("\\D+", "");
        if (digits.isBlank()) return Integer.MAX_VALUE;
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException exception) {
            return Integer.MAX_VALUE;
        }
    }

    private Path resolveLocalUploadPath(String fileUrl) {
        String raw = nullToEmpty(fileUrl).trim();
        if (!raw.startsWith("/uploads/")) return null;
        String pathPart;
        try {
            pathPart = URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException invalidPath) {
            return null;
        }
        String relativePath = pathPart.substring("/uploads/".length()).replace("/", java.io.File.separator);
        Path basePath = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path filePath = basePath.resolve(relativePath).normalize();
        return filePath.startsWith(basePath) ? filePath : null;
    }

    private String lowerText(String value) {
        return nullToEmpty(value).toLowerCase(java.util.Locale.ROOT);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
    private record StoredFile(String fileUrl, String fileName, Long fileSize, String mimeType) {
    }

    private void fillDisplayNames(CourseResource resource) {
        if (resource.getClassId() != null) {
            teachingClassRepository.findById(resource.getClassId())
                    .filter(item -> !Boolean.TRUE.equals(item.getDeleted()))
                    .ifPresent(item -> resource.setClassName(item.getClassName()));
        }
        if (resource.getUploaderId() != null) {
            userRepository.findByIdAndDeletedFalse(resource.getUploaderId())
                    .ifPresent(item -> resource.setUploaderName(item.getRealName()));
        }
    }

    @Transactional
    @PutMapping("/api/resources/{resourceId}")
    public ApiResponse<CourseResource> updateResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long resourceId,
            @RequestBody UpdateResourceRequest request
    ) {
        var teacher = roster.requireTeacher(authorization);
        var classId = courseResourceRepository.classForResource(resourceId);
        if (classId == null) throw new BusinessException(404, "找不到所属教学班，请先核对资料");
        var courseId = lockTeachingScope(authorization, classId);
        CourseResource resource = findTeacherResource(resourceId, teacher);
        if (request.catalogNodeId() != null && request.catalogNodeId() != 0) links.validateCatalog(courseId, request.catalogNodeId());
        if (request.durationSeconds() != null && request.durationSeconds() < 0) throw new BusinessException(400, "时长无效");
        if (request.resourceType() != null && !request.resourceType().equals(resource.getResourceType())
                && !("DOC".equals(request.resourceType()) && "WORD".equals(resource.getResourceType())))
            throw new BusinessException(400, "更换文件类型请另存新资源");
        links.validateNodes(courseId, request.knowledgeNodeIds(), false);
        if (request.fileUrl() != null || request.fileName() != null || request.fileSize() != null || request.mimeType() != null)
            throw new BusinessException(400, "文件内容变动请另存新资源，原始引用保持不变");
        if (request.resourceTitle() != null && (request.resourceTitle().isBlank() || request.resourceTitle().length() > 160))
            throw new BusinessException(400, "资源标题应为 1 至 160 字");
        return updateResourceInternal(resource, request);
    }

    private ApiResponse<CourseResource> updateResourceInternal(CourseResource resource, UpdateResourceRequest request) {
        if (request.resourceTitle() != null) {
            resource.setResourceTitle(request.resourceTitle());
        }
        if (request.catalogNodeId() != null) {
            resource.setCatalogNodeId(request.catalogNodeId() == 0 ? null : request.catalogNodeId());
        }
        if (request.durationSeconds() != null) {
            resource.setDurationSeconds(request.durationSeconds());
        }
        if (request.knowledgeNodeIds() != null) {
            resource.setKnowledgeNodeIdsJson(RequestMaps.json(request.knowledgeNodeIds().stream().distinct().toList()));
        }
        if (request.downloadEnabled() != null) {
            resource.setDownloadEnabled(request.downloadEnabled());
        }
        return ApiResponse.success(courseResourceRepository.save(resource));
    }

    @Transactional
    @DeleteMapping("/api/resources/{resourceId}")
    public ApiResponse<Void> deleteResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long resourceId
    ) {
        var teacher = roster.requireTeacher(authorization);
        teachingClassRepository.lockCourseOwner(teacher)
                .orElseThrow(() -> new BusinessException(403, "当前账号不可用"));
        CourseResource resource = findTeacherResource(resourceId, teacher);
        resource.setDeleted(true);
        courseResourceRepository.save(resource);
        return ApiResponse.success();
    }

    private CourseResource findTeacherResource(Long resourceId, Long teacherId) {
        Set<Long> teacherClassIds = teacherClassIds(teacherId);
        return courseResourceRepository.findById(resourceId)
                .filter(resource -> !Boolean.TRUE.equals(resource.getDeleted()))
                .filter(resource -> isAccessibleResource(resource, teacherId, teacherClassIds))
                .orElseThrow(() -> new BusinessException(404, "资源不存在"));
    }

    private CourseResource findAuthorizedResource(Long resourceId, Long userId) {
        Set<Long> accessibleClassIds = accessibleClassIds(userId);
        return courseResourceRepository.findById(resourceId)
                .filter(resource -> !Boolean.TRUE.equals(resource.getDeleted()))
                .filter(resource -> isAccessibleResource(resource, userId, accessibleClassIds))
                .orElseThrow(() -> new BusinessException(404, "资源不存在"));
    }

    private boolean isAccessibleResource(CourseResource resource, Long userId, Set<Long> accessibleClassIds) {
        if (resource.getClassId() != null) {
            return accessibleClassIds.contains(resource.getClassId());
        }
        return userId != null && userId.equals(resource.getUploaderId());
    }

    private Set<Long> teacherClassIds(Long teacherId) {
        return teachingClassRepository.findByTeacherIdAndDeletedFalse(teacherId).stream()
                .filter(teachingClass -> !"IMPORTED".equals(teachingClass.getClassType()))
                .map(com.smartcourse.backend.entity.TeachingClass::getId)
                .collect(Collectors.toSet());
    }

    private Set<Long> accessibleClassIds(Long userId) {
        var role = userRepository.findByIdAndDeletedFalse(userId)
                .filter(u -> "ENABLED".equals(u.getStatus()))
                .map(User::getUserType).orElseThrow(() -> new BusinessException(403, "当前账号不可用"));
        if ("TEACHER".equals(role)) return teacherClassIds(userId);
        if (!"STUDENT".equals(role)) throw new BusinessException(403, "角色无权读取资源");
        var enrolled = classStudentRepository.findByStudentIdAndDeletedFalse(userId).stream()
                .filter(m -> "ACTIVE".equals(m.getStatus()))
                .map(ClassStudent::getClassId).collect(Collectors.toSet());
        return teachingClassRepository.findAllById(enrolled).stream()
                .filter(c -> !c.getDeleted() && !"IMPORTED".equals(c.getClassType()))
                .map(com.smartcourse.backend.entity.TeachingClass::getId).collect(Collectors.toSet());
    }

    private Long parseUserId(String authorization) {
        return TeacherCourseAccess.userId(authorization);
    }
}
