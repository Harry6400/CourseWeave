package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.teaching.dto.TeachingRequests.VideoEvent;
import com.smartcourse.backend.teaching.dto.TeachingRequests.VideoEdit;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.VideoLearningLog;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.entity.CourseVideo;
import com.smartcourse.backend.teaching.repository.CourseVideoRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.repository.VideoLearningLogRepository;
import com.smartcourse.backend.teaching.service.RosterAccess;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Legacy course videos are scoped to the actual class, independently of the teaching resource library. */
@RestController
@RequestMapping("/api/videos")
public class VideoController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final CourseVideoRepository videos;
    private final VideoLearningLogRepository logs;
    private final TeachingClassRepository classes;
    private final UserRepository users;
    private final RosterAccess roster;

    @Value("${file.upload-dir:uploads}")
    private String uploadDir;

    public VideoController(CourseVideoRepository videos, VideoLearningLogRepository logs,
                           TeachingClassRepository classes, UserRepository users, RosterAccess roster) {
        this.videos = videos;
        this.logs = logs;
        this.classes = classes;
        this.users = users;
        this.roster = roster;
    }

    private List<Long> visibleClasses(String auth) {
        Long id = TeacherCourseAccess.userId(auth);
        var actor = users.findByIdAndDeletedFalse(id).filter(u -> "ENABLED".equals(u.getStatus()))
                .orElseThrow(() -> new BusinessException(403, "账号不可用"));
        return switch (actor.getUserType()) {
            case "STUDENT" -> videos.studentClasses(id);
            case "TEACHER" -> classes.findByTeacherIdAndDeletedFalse(id).stream()
                    .filter(c -> !"IMPORTED".equals(c.getClassType())).map(c -> c.getId()).toList();
            default -> throw new BusinessException(403, "无权访问教学视频");
        };
    }

    private CourseVideo video(Long id) {
        if (id == null || id <= 0) throw new BusinessException(400, "无效的视频编号");
        return videos.findById(id).filter(v -> !v.getDeleted())
                .orElseThrow(() -> new BusinessException(404, "视频不存在"));
    }

    private CourseVideo studentVideo(Long studentId, Long id) {
        var video = video(id);
        if (!videos.studentClasses(studentId).contains(video.getClassId())) {
            throw new BusinessException(403, "仅限本班学生访问");
        }
        return video;
    }

    @GetMapping
    public ApiResponse<List<CourseVideo>> listVideos(
            @RequestParam(required = false) Long classId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        var allowed = visibleClasses(auth);
        if (classId != null) {
            if (!allowed.contains(classId)) throw new BusinessException(403, "无权查看该教学班");
            allowed = List.of(classId);
        }
        return ApiResponse.success(allowed.isEmpty() ? List.of() : videos.findByClassIdInAndDeletedFalseOrderBySortOrderAscIdAsc(allowed));
    }

    @GetMapping("/{videoId}")
    public ApiResponse<CourseVideo> getVideo(@PathVariable Long videoId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        var allowed = visibleClasses(auth);
        var video = video(videoId);
        if (!allowed.contains(video.getClassId())) throw new BusinessException(403, "无权查看该视频");
        return ApiResponse.success(video);
    }

    private void validate(String title, String chapter, Integer duration) {
        if (title == null || title.isBlank() || title.length() > 160 || (chapter != null && chapter.length() > 160))
            throw new BusinessException(400, "请填写视频标题，标题和章节名不超过 160 个字符");
        if (duration != null && duration < 0) throw new BusinessException(400, "视频时长不能为负数");
    }

    @Transactional
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<CourseVideo> uploadVideo(
            @RequestParam("file") MultipartFile file,
            @RequestParam Long classId,
            @RequestParam Long uploaderId,
            @RequestParam String title,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String chapterTitle,
            @RequestParam(required = false) Integer durationSeconds,
            @RequestParam(defaultValue = "0") Integer sortOrder,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        Long teacher = roster.requireTeacher(auth);
        if (!teacher.equals(uploaderId)) throw new BusinessException(403, "上传人须为当前教师");
        roster.ownedClass(teacher, classId, true);
        validate(title, chapterTitle, durationSeconds);
        String name = Objects.toString(file.getOriginalFilename(), "");
        if (file.isEmpty() || name.length() > 255 || name.contains("/") || name.contains("\\")
                || !name.matches("(?i).+\\.(mp4|webm|mov|m4v|ogg|ogv|avi|mkv|mpeg|mpg)")) {
            throw new BusinessException(400, "请选择有效的视频文件");
        }
        String type = Objects.toString(file.getContentType(), "application/octet-stream");
        if (type.length() > 128 || (!type.startsWith("video/") && !type.equals("application/octet-stream")))
            throw new BusinessException(400, "视频文件类型无效");
        String folder = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy/MM"));
        String storedName = UUID.randomUUID() + name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        Path path = Path.of(uploadDir, folder, storedName).toAbsolutePath().normalize();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try { Files.deleteIfExists(path); }
                    catch (IOException ex) { org.slf4j.LoggerFactory.getLogger(VideoController.class).warn("视频回滚清理失败", ex); }
                }
            }
        });
        try (var stream = file.getInputStream()) {
            Files.createDirectories(path.getParent());
            Files.copy(stream, path);
        } catch (IOException e) {
            throw new BusinessException(500, "视频文件保存失败");
        }
        var video = new CourseVideo();
        video.setClassId(classId);
        video.setUploaderId(teacher);
        video.setTitle(title.strip());
        video.setDescription(description);
        video.setChapterTitle(chapterTitle);
        video.setFileUrl("/uploads/" + folder + "/" + storedName);
        video.setFileName(name);
        video.setFileSize(file.getSize());
        video.setMimeType(type);
        video.setDurationSeconds(durationSeconds);
        video.setSortOrder(sortOrder);
        return ApiResponse.success(videos.save(video));
    }

    @PutMapping("/{videoId}")
    public ApiResponse<CourseVideo> updateVideo(
            @PathVariable Long videoId, @RequestBody Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        Long teacher = roster.requireTeacher(auth);
        var video = video(videoId);
        roster.ownedClass(teacher, video.getClassId(), false);
        VideoEdit changes;
        try {
            changes = JSON.convertValue(body, VideoEdit.class);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(400, "请检查视频信息格式");
        }
        if (changes.title() != null) video.setTitle(changes.title().strip());
        if (body.containsKey("description")) video.setDescription(changes.description());
        if (body.containsKey("chapterTitle")) video.setChapterTitle(changes.chapterTitle());
        if (changes.durationSeconds() != null) video.setDurationSeconds(changes.durationSeconds());
        if (changes.sortOrder() != null) video.setSortOrder(changes.sortOrder());
        validate(video.getTitle(), video.getChapterTitle(), video.getDurationSeconds());
        return ApiResponse.success(videos.save(video));
    }

    @DeleteMapping("/{videoId}")
    public ApiResponse<Void> deleteVideo(@PathVariable Long videoId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        Long teacher = roster.requireTeacher(auth);
        var video = video(videoId);
        roster.ownedClass(teacher, video.getClassId(), false);
        video.setDeleted(true);
        videos.save(video);
        return ApiResponse.success();
    }

    @PostMapping("/{videoId}/logs")
    public ApiResponse<VideoLearningLog> createVideoLog(
            @PathVariable Long videoId, @RequestBody VideoEvent body,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        Long student = roster.requireRole(auth, "STUDENT");
        if (!student.equals(body.studentId())) throw new BusinessException(403, "只能记录本人播放行为");
        var video = studentVideo(student, videoId);
        Integer start = body.playStartSecond(), end = body.playEndSecond(), watched = body.watchedSeconds();
        String action = Objects.toString(body.actionType(), "").strip().toUpperCase(Locale.ROOT);
        boolean skipped = action.contains("SEEK") || action.contains("SKIP");
        if (start == null || end == null || watched == null || start < 0 || end < 0 || watched < 0
                || (!skipped && (end < start || watched > end - start))
                || (video.getDurationSeconds() != null && video.getDurationSeconds() > 0
                    && Math.max(start, end) > video.getDurationSeconds())
                || action.isEmpty() || action.length() > 32 || action.startsWith("RESOURCE_")
                || (body.clientSessionId() != null && body.clientSessionId().length() > 128)) {
            throw new BusinessException(400, "请检查播放起止时间、观看时长或操作类型");
        }
        var log = new VideoLearningLog();
        // Positive IDs are course_video rows. Resource videos use negative IDs and a resourceId.
        log.setVideoId(videoId);
        log.setStudentId(student);
        log.setPlayStartSecond(start);
        log.setPlayEndSecond(end);
        log.setWatchedSeconds(skipped ? 0 : watched);
        log.setActionType(action);
        log.setClientSessionId(body.clientSessionId());
        log.setEventAt(LocalDateTime.now());
        return ApiResponse.success(logs.save(log));
    }

    @GetMapping("/{videoId}/progress")
    public ApiResponse<Map<String, Object>> getVideoProgress(
            @PathVariable Long videoId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        Long student = roster.requireRole(auth, "STUDENT");
        studentVideo(student, videoId);
        long watched = logs.findByVideoIdAndStudentId(videoId, student).stream()
                .filter(l -> !l.getDeleted() && !l.getActionType().startsWith("RESOURCE_"))
                .filter(l -> !l.getActionType().contains("SEEK") && !l.getActionType().contains("SKIP"))
                .mapToLong(l -> Math.max(0, l.getWatchedSeconds())).sum();
        return ApiResponse.success(Map.of("videoId", videoId, "studentId", student, "watchedSeconds", watched));
    }
}
