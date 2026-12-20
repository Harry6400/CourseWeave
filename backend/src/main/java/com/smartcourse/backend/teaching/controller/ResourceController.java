package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.controller.RequestMaps;
import com.smartcourse.backend.teaching.service.MaterialJobs;
import com.smartcourse.backend.teaching.service.OfficePreview;
import com.smartcourse.backend.teaching.material.ResourceFiles;
import com.smartcourse.backend.teaching.material.EditionFiles;
import com.smartcourse.backend.teaching.material.VideoTracking;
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
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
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

    @Autowired private com.smartcourse.backend.teaching.material.MaterialAccess materialAccess;
    @Autowired private MaterialJobs jobs;
    @Autowired private EditionFiles originals;

    private final CourseResourceRepository courseResourceRepository;
    private final VideoLearningLogRepository videoLearningLogRepository;
    private final TeachingClassRepository teachingClassRepository;
    private final UserRepository userRepository;
    private final ClassStudentRepository classStudentRepository;

    @Value("${file.upload-dir:uploads}")
    private String uploadDir;

    public ResourceController(
            CourseResourceRepository courseResourceRepository,
            VideoLearningLogRepository videoLearningLogRepository,
            TeachingClassRepository teachingClassRepository,
            UserRepository userRepository
    ) {
        this(courseResourceRepository, videoLearningLogRepository, teachingClassRepository, userRepository, null);
    }

    @Autowired
    public ResourceController(
            CourseResourceRepository courseResourceRepository,
            VideoLearningLogRepository videoLearningLogRepository,
            TeachingClassRepository teachingClassRepository,
            UserRepository userRepository,
            ClassStudentRepository classStudentRepository
    ) {
        this.courseResourceRepository = courseResourceRepository;
        this.videoLearningLogRepository = videoLearningLogRepository;
        this.teachingClassRepository = teachingClassRepository;
        this.userRepository = userRepository;
        this.classStudentRepository = classStudentRepository;
    }

    public ApiResponse<CourseResource> createResource(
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
        return saveUploadedResource(classId, catalogNodeId, uploaderId, resourceTitle, resourceType,
                durationSeconds, knowledgeNodeIds, downloadEnabled, file);
    }

    @Operation(summary = "创建课程资源", description = "使用 multipart/form-data 上传资源文件，Swagger UI 会显示文件选择控件。")
    @PostMapping(value = "/api/resources", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<CourseResource> createResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Parameter(description = "班级 ID", required = true) @RequestParam Long classId,
            @Parameter(description = "所属课程目录节点 ID，空表示整门课程共享") @RequestParam(required = false) Long catalogNodeId,
            @Parameter(description = "上传人 ID", required = true) @RequestParam Long uploaderId,
            @Parameter(description = "资源标题", required = true) @RequestParam String resourceTitle,
            @Parameter(description = "资源类型：VIDEO、PDF、PPT、DOC、LINK", required = true) @RequestParam String resourceType,
            @Parameter(description = "视频时长，单位秒") @RequestParam(required = false) Integer durationSeconds,
            @Parameter(description = "关联知识点 ID 列表，可重复传参") @RequestParam(required = false) List<Long> knowledgeNodeIds,
            @Parameter(description = "是否允许下载") @RequestParam(required = false) Boolean downloadEnabled,
            @Parameter(description = "资源文件", required = true) @RequestPart("file") MultipartFile file
    ) {
        Long teacherId = parseUserId(authorization);
        ensureTeacherClass(classId, teacherId);
        return saveUploadedResource(classId, catalogNodeId, teacherId, resourceTitle, resourceType,
                durationSeconds, knowledgeNodeIds, downloadEnabled, file);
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

    public ApiResponse<PageResult<CourseResource>> listResources(
            Long classId,
            String resourceType,
            String keyword,
            Integer page,
            Integer pageSize
    ) {
        return listResourcesInternal(null, classId, resourceType, keyword, page, pageSize, false);
    }

    @GetMapping("/api/resources")
    public ApiResponse<PageResult<CourseResource>> listResources(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false) Long classId,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer pageSize
    ) {
        return listResourcesInternal(parseUserId(authorization), classId, resourceType, keyword, page, pageSize, true);
    }

    private ApiResponse<PageResult<CourseResource>> listResourcesInternal(
            Long userId,
            Long classId,
            String resourceType,
            String keyword,
            Integer page,
            Integer pageSize,
            boolean filterByUser
    ) {
        Set<Long> accessibleClassIds = filterByUser ? accessibleClassIds(userId) : Set.of();
        var overrides = audienceOverrides(userId, classId == null ? accessibleClassIds :
                accessibleClassIds.contains(classId) ? Set.of(classId) : Set.of());
        String safeKeyword = keyword == null ? "" : keyword.trim();
        var shared = overrides.entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey).collect(Collectors.toSet());
        var candidates = filterByUser ? courseResourceRepository.accessibleCandidates(accessibleClassIds, shared, userId)
                : courseResourceRepository.findAll();
        Map<Long,String> classNames = new LinkedHashMap<>(), uploaders = new LinkedHashMap<>();
        List<CourseResource> records = candidates.stream()
                .filter(resource -> !Boolean.TRUE.equals(resource.getDeleted()))
                .filter(resource -> !filterByUser || overrides.getOrDefault(resource.getId(), isAccessibleResource(resource, userId, accessibleClassIds)))
                .filter(resource -> classId == null || classId.equals(resource.getClassId()) || Boolean.TRUE.equals(overrides.get(resource.getId())))
                .filter(resource -> resourceType == null || resourceType.isBlank() || resourceType.equals(resource.getResourceType()))
                .filter(resource -> safeKeyword.isBlank()
                        || resource.getResourceTitle().contains(safeKeyword)
                        || (resource.getFileName() != null && resource.getFileName().contains(safeKeyword)))
                .peek(r -> fillDisplayNames(r,classNames,uploaders))
                .toList();
        return ApiResponse.success(new PageResult<>(records, page, pageSize, (long) records.size()));
    }

    public ApiResponse<CourseResource> getResource(Long resourceId) {
        return ApiResponse.success(findActiveResource(resourceId));
    }

    @GetMapping("/api/resources/{resourceId}")
    public ApiResponse<CourseResource> getResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long resourceId
    ) {
        return ApiResponse.success(findAuthorizedResource(resourceId, parseUserId(authorization)));
    }


    @GetMapping("/api/resources/{resourceId}/preview")
    public ApiResponse<Map<String, Object>> previewResource(
            @RequestHeader(value = "Authorization", required = false) String auth, @PathVariable Long resourceId) {
        CourseResource resource = findAuthorizedResource(resourceId, parseUserId(auth));
        return ApiResponse.success(jobs.run(() -> EditionFiles.managed(resource)
                ? OfficePreview.read(resource, () -> originals.resolve(resource))
                : OfficePreview.read(uploadDir,resource)));
    }

    @PostMapping(value = "/api/files/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<FileUploadResponse> uploadFile(@RequestParam("file") MultipartFile file) {
        var storedFile = ResourceFiles.store(uploadDir, file);
        return ApiResponse.success(new FileUploadResponse(
                storedFile.fileUrl(),
                storedFile.fileName(),
                storedFile.fileSize(),
                storedFile.mimeType()
        ));
    }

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
        Long teacherId = parseUserId(authorization);
        ensureTeacherClass(classId, teacherId);
        return saveResourceUpload(file, classId, catalogNodeId, teacherId, resourceTitle, resourceType, durationSeconds, downloadEnabled);
    }

    public ApiResponse<CourseResource> uploadAndCreateResource(
            MultipartFile file,
            Long classId,
            Long catalogNodeId,
            Long uploaderId,
            String resourceTitle,
            String resourceType,
            Integer durationSeconds,
            Boolean downloadEnabled
    ) {
        return saveResourceUpload(file, classId, catalogNodeId, uploaderId, resourceTitle, resourceType, durationSeconds, downloadEnabled);
    }

    private ApiResponse<CourseResource> saveResourceUpload(
            MultipartFile file,
            Long classId,
            Long catalogNodeId,
            Long uploaderId,
            String resourceTitle,
            String resourceType,
            Integer durationSeconds,
            Boolean downloadEnabled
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
        resource.setPreviewStatus("READY");
        resource.setDownloadEnabled(Boolean.TRUE.equals(downloadEnabled));
        resource.setSortOrder(0);
        return ApiResponse.success(courseResourceRepository.save(resource));
    }

    @PostMapping("/api/video-logs")
    public ApiResponse<VideoLearningLog> createResourceVideoLog(
            @RequestHeader(value="Authorization",required=false) String auth,
            @RequestBody CreateVideoLogRequest request) {
        Long studentId=parseUserId(auth);
        if (request == null || request.resourceId() == null) {
            throw new BusinessException(400, "日志参数不完整");
        }
        if ((request.studentId()!=null && !studentId.equals(request.studentId()))
                || userRepository.findByIdAndDeletedFalse(studentId).filter(u->"STUDENT".equals(u.getUserType())
                        && "ENABLED".equals(u.getStatus())).isEmpty())
            throw new BusinessException(403,"请使用本人有效的学生身份记录视频");
        CourseResource resource = findAuthorizedResource(request.resourceId(),studentId);
        if (!"VIDEO".equalsIgnoreCase(resource.getResourceType())) {
            throw new BusinessException(400, "只有视频资源可以记录学习日志");
        }

        int start = Math.max(0, java.util.Objects.requireNonNullElse(request.playStartSecond(),0));
        int end = Math.max(start, java.util.Objects.requireNonNullElse(request.playEndSecond(),0));
        int watched = Math.max(0, java.util.Objects.requireNonNullElse(request.watchedSeconds(),0));
        if (watched == 0 && end > start) {
            watched = end - start;
        }

        VideoLearningLog log = new VideoLearningLog();
        log.setResourceId(resource.getId());
        log.setVideoId(resourceLogVideoId(resource.getId()));
        log.setStudentId(studentId);
        log.setPlayStartSecond(start);
        log.setPlayEndSecond(end);
        log.setWatchedSeconds(watched);
        log.setActionType(normalizeResourceAction(request.actionType()));
        log.setClientSessionId(request.clientSessionId());
        log.setEventAt(LocalDateTime.now());
        return ApiResponse.success(videoLearningLogRepository.save(log));
    }

    @GetMapping("/api/resources/{resourceId}/tracking")
    public ApiResponse<Map<String, Object>> getResourceTracking(
            @RequestHeader(value = "Authorization", required = false) String auth, @PathVariable Long resourceId) {
        CourseResource resource = findTeacherResource(resourceId, parseUserId(auth));
        List<VideoLearningLog> logs = "VIDEO".equalsIgnoreCase(resource.getResourceType())
                ? videoLearningLogRepository.findByResourceIdOrVideoId(resourceId, resourceLogVideoId(resourceId))
                : List.of();
        return ApiResponse.success(VideoTracking.summarize(resource, logs));
    }

    private CourseResource findActiveResource(Long resourceId) {
        return courseResourceRepository.findById(resourceId)
                .filter(item -> !Boolean.TRUE.equals(item.getDeleted()))
                .orElseThrow(() -> new BusinessException(404, "资源不存在"));
    }

    private Long resourceLogVideoId(Long resourceId) {
        return -Math.abs(resourceId);
    }

    private String normalizeResourceAction(String actionType) {
        String action = actionType == null || actionType.isBlank() ? "PLAY" : actionType.trim().toUpperCase();
        return action.startsWith("RESOURCE_") ? action : "RESOURCE_" + action;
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

    @PutMapping("/api/resources/{resourceId}")
    public ApiResponse<CourseResource> updateResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long resourceId,
            @RequestBody UpdateResourceRequest request
    ) {
        CourseResource resource = findTeacherResource(resourceId, parseUserId(authorization));
        if (materialAccess != null && materialAccess.versioned(resourceId))
            throw new BusinessException(409, "版本资料请在资料详情中核对版本和可见范围后保存");
        return updateResourceInternal(resource, request);
    }

    void editEdition(String auth, Long resourceId, UpdateResourceRequest metadata) {
        updateResourceInternal(findTeacherResource(resourceId, parseUserId(auth)), metadata);
    }

    public ApiResponse<CourseResource> updateResource(Long resourceId, UpdateResourceRequest request) {
        CourseResource resource = courseResourceRepository.findById(resourceId)
                .orElseThrow(() -> new BusinessException(404, "资源不存在"));
        return updateResourceInternal(resource, request);
    }

    private ApiResponse<CourseResource> updateResourceInternal(CourseResource resource, UpdateResourceRequest request) {
        if (request.resourceTitle() != null) {
            resource.setResourceTitle(request.resourceTitle());
        }
        if (request.resourceType() != null) {
            resource.setResourceType(request.resourceType());
        }
        resource.setCatalogNodeId(request.catalogNodeId());
        if (request.fileUrl() != null) {
            resource.setFileUrl(request.fileUrl());
        }
        if (request.fileName() != null) {
            resource.setFileName(request.fileName());
        }
        if (request.fileSize() != null) {
            resource.setFileSize(request.fileSize());
        }
        if (request.mimeType() != null) {
            resource.setMimeType(request.mimeType());
        }
        if (request.durationSeconds() != null) {
            resource.setDurationSeconds(request.durationSeconds());
        }
        if (request.knowledgeNodeIds() != null) {
            resource.setKnowledgeNodeIdsJson(RequestMaps.json(request.knowledgeNodeIds()));
        }
        if (request.downloadEnabled() != null) {
            resource.setDownloadEnabled(request.downloadEnabled());
        }
        return ApiResponse.success(courseResourceRepository.save(resource));
    }

    @DeleteMapping("/api/resources/{resourceId}")
    public ApiResponse<Void> deleteResource(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long resourceId
    ) {
        CourseResource resource = findTeacherResource(resourceId, parseUserId(authorization));
        resource.setDeleted(true);
        courseResourceRepository.save(resource);
        return ApiResponse.success();
    }

    public ApiResponse<Void> deleteResource(Long resourceId) {
        CourseResource resource = courseResourceRepository.findById(resourceId)
                .orElseThrow(() -> new BusinessException(404, "资源不存在"));
        resource.setDeleted(true);
        courseResourceRepository.save(resource);
        return ApiResponse.success();
    }

    private CourseResource findTeacherResource(Long resourceId, Long teacherId) {
        Set<Long> teacherClassIds = teacherClassIds(teacherId);
        return courseResourceRepository.findById(resourceId)
                .filter(resource -> !Boolean.TRUE.equals(resource.getDeleted()))
                .filter(resource -> isTeacherResource(resource, teacherId, teacherClassIds))
                .orElseThrow(() -> new BusinessException(404, "资源不存在"));
    }

    private Map<Long,Boolean> audienceOverrides(Long userId, Set<Long> memberships) {
        if (userId == null || materialAccess == null || !userRepository.findByIdAndDeletedFalse(userId)
                .map(u -> "STUDENT".equals(u.getUserType())).orElse(false)) return Map.of();
        return materialAccess.overrides(memberships);
    }

    private CourseResource findAuthorizedResource(Long resourceId, Long userId) {
        Set<Long> accessibleClassIds = accessibleClassIds(userId);
        return courseResourceRepository.findById(resourceId)
                .filter(resource -> !Boolean.TRUE.equals(resource.getDeleted()))
                .filter(resource -> audienceOverrides(userId, accessibleClassIds).getOrDefault(resourceId, isAccessibleResource(resource, userId, accessibleClassIds)))
                .orElseThrow(() -> new BusinessException(404, "资源不存在"));
    }

    private boolean isAccessibleResource(CourseResource resource, Long userId, Set<Long> accessibleClassIds) {
        if (resource.getClassId() != null) {
            return accessibleClassIds.contains(resource.getClassId());
        }
        return userId != null && userId.equals(resource.getUploaderId());
    }

    private boolean isTeacherResource(CourseResource resource, Long teacherId, Set<Long> teacherClassIds) {
        if (resource.getClassId() != null) {
            return teacherClassIds.contains(resource.getClassId());
        }
        return teacherId != null && teacherId.equals(resource.getUploaderId());
    }

    private void ensureTeacherClass(Long classId, Long teacherId) {
        if (classId == null || !teacherClassIds(teacherId).contains(classId)) {
            throw new BusinessException(403, "无权操作该教学班");
        }
    }

    private Set<Long> teacherClassIds(Long teacherId) {
        return teachingClassRepository.findByTeacherIdAndDeletedFalse(teacherId).stream()
                .filter(teachingClass -> !"IMPORTED".equals(teachingClass.getClassType()))
                .map(com.smartcourse.backend.entity.TeachingClass::getId)
                .collect(Collectors.toSet());
    }

    private Set<Long> accessibleClassIds(Long userId) {
        String userType = userRepository.findByIdAndDeletedFalse(userId)
                .filter(user -> "ENABLED".equals(user.getStatus()))
                .map(User::getUserType)
                .filter(type -> "TEACHER".equals(type) || "STUDENT".equals(type))
                .orElseThrow(() -> new BusinessException(403, "当前账号不可访问教学资源"));
        if ("STUDENT".equals(userType)) {
            if (classStudentRepository == null) return Set.of();
            return classStudentRepository.findByStudentIdAndDeletedFalse(userId).stream()
                    .filter(member -> "ACTIVE".equals(member.getStatus()))
                    .map(ClassStudent::getClassId)
                    .collect(Collectors.toSet());
        }
        return teacherClassIds(userId);
    }

    private Long parseUserId(String authorization) {
        if (authorization == null || !authorization.matches("Bearer user-[0-9]{1,18}")) {
            throw new BusinessException(401, "未登录或登录已过期");
        }
        return Long.valueOf(authorization.substring("Bearer user-".length()));
    }
}
