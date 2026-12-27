package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.teaching.dto.TeachingRequests.ReuseRequest;
import com.smartcourse.backend.controller.RequestMaps;
import com.smartcourse.backend.teaching.service.*;
import com.smartcourse.backend.teaching.material.EditionFiles;
import com.smartcourse.backend.teaching.material.MaterialAccess;
import com.smartcourse.backend.teaching.material.ResourceFiles;
import com.smartcourse.backend.teaching.material.VideoTracking;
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
import java.io.IOException;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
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

@RestController
public class ResourceController {
    private final KnowledgeLinkService links;
    private final ResourceQueryService queries;
    private final ResourceEvidenceService evidence;
    private final RosterAccess roster;
    private final MaterialAccess materialAccess;
    private final EditionFiles originals;
    private final MaterialJobs jobs;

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
        return ApiResponse.success(jobs.run(() -> evidence.find(courseId, file)));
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
                              ResourceEvidenceService evidence, RosterAccess roster, MaterialAccess materialAccess,
                              EditionFiles originals, MaterialJobs jobs) {
        this.materialAccess = materialAccess;
        this.originals = originals;
        this.jobs = jobs;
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
        var storedFile = ResourceFiles.store(uploadDir, file);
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
        if ("LINK".equals(source.getResourceType()) || materialAccess.versioned(resourceId))
            throw new BusinessException(400, "仅支持复用旧版班级文件。版本资料请在资料详情中修改发布范围。");
        try {
            OfficePreview.resolve(uploadDir, source.getFileUrl());
        } catch (IOException | IllegalArgumentException error) {
            throw new BusinessException(400, "只能复用仍可读取的本地资料文件");
        }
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
        var viewer = viewer(user);
        Set<Long> published = Set.of();
        if (viewer.student()) {
            var memberships = classId == null ? viewer.classes()
                    : viewer.classes().contains(classId) ? Set.of(classId) : Set.<Long>of();
            published = materialAccess.overrides(memberships).entrySet().stream()
                    .filter(Map.Entry::getValue).map(Map.Entry::getKey).collect(Collectors.toSet());
        }
        var result = queries.page(user, viewer.classes(), viewer.student(), published,
                courseId, classId, catalogNodeId, resourceType, keyword, page, pageSize);
        Map<Long, String> names = new LinkedHashMap<>(), uploaders = new LinkedHashMap<>();
        result.getRecords().forEach(file -> fillDisplayNames(file, names, uploaders));
        return ApiResponse.success(result);
    }

    @GetMapping("/api/resources/{resourceId}")
    public ApiResponse<CourseResource> getResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long resourceId
    ) {
        var file = findAuthorizedResource(resourceId, parseUserId(authorization));
        fillDisplayNames(file, new LinkedHashMap<>(), new LinkedHashMap<>());
        return ApiResponse.success(file);
    }

    @GetMapping("/api/resources/{resourceId}/preview")
    public ApiResponse<Map<String, Object>> previewResource(@PathVariable Long resourceId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        CourseResource resource = findAuthorizedResource(resourceId, parseUserId(auth));
        return ApiResponse.success(jobs.run(() -> EditionFiles.managed(resource)
                ? OfficePreview.read(resource, () -> originals.resolve(resource))
                : OfficePreview.read(uploadDir,resource)));
    }

    @PostMapping(value = "/api/files/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<FileUploadResponse> uploadFile(@RequestParam("file") MultipartFile file,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        roster.requireTeacher(auth);
        var storedFile = ResourceFiles.store(uploadDir, file);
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
        if (request == null || request.resourceId() == null) {
            throw new BusinessException(400, "日志参数不完整");
        }
        if (request.studentId() != null && !actor.equals(request.studentId())) throw new BusinessException(403, "只能记录本人播放行为");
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
        log.setStudentId(actor);
        log.setPlayStartSecond(start);
        log.setPlayEndSecond(end);
        log.setWatchedSeconds(watched);
        log.setActionType(action);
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
        return ApiResponse.success(VideoTracking.summarize(resource, logs));
    }

    private Long resourceLogVideoId(Long resourceId) {
        return -Math.abs(resourceId);
    }

    private String normalizeResourceAction(String actionType) {
        String action = actionType == null || actionType.isBlank() ? "PLAY" : actionType.trim().toUpperCase();
        return action.startsWith("RESOURCE_") ? action : "RESOURCE_" + action;
    }

    private int valueOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    private void fillDisplayNames(CourseResource resource, Map<Long,String> classNames, Map<Long,String> uploaders) {
        if (resource.getClassId() != null) {
            Long id = resource.getClassId();
            if (!classNames.containsKey(id)) classNames.put(id, teachingClassRepository.findById(id)
                    .filter(item -> !Boolean.TRUE.equals(item.getDeleted())).map(item -> item.getClassName()).orElse(null));
            resource.setClassName(classNames.get(id));
        }
        if (resource.getUploaderId() != null) {
            Long id = resource.getUploaderId();
            if (!uploaders.containsKey(id)) uploaders.put(id,userRepository.findByIdAndDeletedFalse(id).map(User::getRealName).orElse(null));
            resource.setUploaderName(uploaders.get(id));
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
        if (materialAccess.versioned(resourceId))
            throw new BusinessException(409, "版本资料请在资料详情中核对版本和可见范围后保存");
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

    // EditionController already holds the course lock and validates the version, chapter and audience.
    void editEdition(String auth, Long resourceId, UpdateResourceRequest metadata) {
        var resource = findTeacherResource(resourceId, parseUserId(auth));
        if (metadata.durationSeconds() != null && metadata.durationSeconds() < 0)
            throw new BusinessException(400, "时长无效");
        if (metadata.resourceType() != null) resource.setResourceType(metadata.resourceType());
        resource.setCatalogNodeId(metadata.catalogNodeId());
        updateResourceInternal(resource, metadata);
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
        Long room = courseResourceRepository.classForResource(resourceId);
        if (room != null) lockTeachingScope(authorization, room);
        CourseResource resource = findTeacherResource(resourceId, teacher);
        materialAccess.deleted(resourceId);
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
        var viewer = viewer(userId);
        return courseResourceRepository.findById(resourceId)
                .filter(resource -> !Boolean.TRUE.equals(resource.getDeleted()))
                .filter(resource -> {
                    if (viewer.student() && materialAccess.versioned(resourceId)) {
                        return Boolean.TRUE.equals(materialAccess.overrides(viewer.classes()).get(resourceId));
                    }
                    return isAccessibleResource(resource, userId, viewer.classes());
                })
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

    private record Viewer(boolean student, Set<Long> classes) {}

    private Viewer viewer(Long userId) {
        var role = userRepository.findByIdAndDeletedFalse(userId)
                .filter(u -> "ENABLED".equals(u.getStatus()))
                .map(User::getUserType).orElseThrow(() -> new BusinessException(403, "当前账号不可用"));
        if ("TEACHER".equals(role)) return new Viewer(false, teacherClassIds(userId));
        if (!"STUDENT".equals(role)) throw new BusinessException(403, "角色无权读取资源");
        var enrolled = classStudentRepository.findByStudentIdAndDeletedFalse(userId).stream()
                .filter(m -> "ACTIVE".equals(m.getStatus()))
                .map(ClassStudent::getClassId).collect(Collectors.toSet());
        var memberships = teachingClassRepository.findAllById(enrolled).stream()
                .filter(c -> !c.getDeleted() && !"IMPORTED".equals(c.getClassType()))
                .map(com.smartcourse.backend.entity.TeachingClass::getId).collect(Collectors.toSet());
        return new Viewer(true, memberships);
    }

    private Long parseUserId(String authorization) {
        return TeacherCourseAccess.userId(authorization);
    }
}
