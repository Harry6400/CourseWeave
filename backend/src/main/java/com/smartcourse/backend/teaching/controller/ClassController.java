package com.smartcourse.backend.teaching.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.controller.RequestMaps;
import com.smartcourse.backend.teaching.roster.RosterWindow;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.PageResult;
import com.smartcourse.backend.teaching.dto.TeachingRequests.AddClassStudentRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateClassRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.JoinClassRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateClassRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.FoundationStudent;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import com.smartcourse.backend.teaching.service.PythonCourse;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.service.FoundationDataService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/classes")
public class ClassController {

    private static final ObjectMapper COURSE_INFO = new ObjectMapper();
    private final TeachingClassRepository teachingClassRepository;
    private final ClassStudentRepository classStudentRepository;
    private final UserRepository userRepository;
    private final FoundationDataService foundationDataService;

    public ClassController(
            TeachingClassRepository teachingClassRepository,
            ClassStudentRepository classStudentRepository,
            UserRepository userRepository,
            FoundationDataService foundationDataService
    ) {
        this.teachingClassRepository = teachingClassRepository;
        this.classStudentRepository = classStudentRepository;
        this.userRepository = userRepository;
        this.foundationDataService = foundationDataService;
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> createClass(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody CreateClassRequest request
    ) {
        Long teacherId = parseUserId(authorization);
        TeachingClass teachingClass = new TeachingClass();
        teachingClass.setTeacherId(teacherId);
        teachingClass.setClassName(request.className());
        teachingClass.setSemester(request.semester());
        teachingClass.setCourseInfoJson(buildCourseInfoJson(
                PythonCourse.require(request.courseName()), request.courseCode(), request.department(),
                request.credit(), request.hours(), request.examType(),
                request.teacher(), request.prerequisite(), request.textbook(),
                request.courseDescription(), request.coverUrl(), teacherId));
        teachingClass.setStartDate(request.startDate());
        teachingClass.setEndDate(request.endDate());
        teachingClass.setStatus("OPEN");
        teachingClass.setClassType("COURSE");
        teachingClass.setInviteCode(generateInviteCode());
        return ApiResponse.success(toClassSummary(teachingClassRepository.save(teachingClass)));
    }

    @GetMapping
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApiResponse<PageResult<Map<String, Object>>> listClasses(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer pageSize
    ) {
        Long teacherId = parseUserId(authorization);
        var allRecords = teachingClassRepository.findByTeacherIdAndDeletedFalse(teacherId).stream()
                .filter(tc -> !"IMPORTED".equals(tc.getClassType()))
                .toList();
        var window = RosterWindow.of(page, pageSize);
        var rows = window.slice(allRecords);
        if (rows.isEmpty()) return ApiResponse.success(window.result(List.of(), allRecords.size()));
        var counts = new java.util.HashMap<Long, Long>();
        for (var size : classStudentRepository.studentCounts(rows.stream().map(TeachingClass::getId).toList())) {
            counts.put(size.getGroupId(), size.getAmount());
        }
        String name = resolveTeacherName(teacherId);
        return ApiResponse.success(window.result(
                rows.stream().map(c -> toClassSummary(c, name, counts.getOrDefault(c.getId(), 0L))).toList(),
                allRecords.size()));
    }

    @GetMapping("/imported")
    public ApiResponse<List<Map<String, Object>>> listImportedClasses(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireTeacherAccount(userRepository, authorization);
        return ApiResponse.success(foundationDataService.activeClasses().stream()
                .map(foundationDataService::classSummary)
                .toList());
    }

    @GetMapping("/{classId}")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApiResponse<Map<String, Object>> getClassDetail(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId
    ) {
        Long teacherId = parseUserId(authorization);
        return ApiResponse.success(toClassSummary(findTeacherClass(classId, teacherId)));
    }

    private void requireOpenClass(String auth, Long classId) {
        var row = findTeacherClass(classId, requireTeacherAccount(userRepository, auth));
        if (!"OPEN".equals(row.getStatus())) throw new BusinessException(409, "教学班已归档");
    }

    @PostMapping("/{classId}/students")
    public ApiResponse<ClassStudent> addStudent(@RequestHeader(value = "Authorization", required = false) String authorization, @PathVariable Long classId, @RequestBody AddClassStudentRequest request) {
        requireOpenClass(authorization, classId);
        Long studentId = resolveStudentId(request);
        classStudentRepository.findByClassIdAndStudentIdAndDeletedFalse(classId, studentId)
                .ifPresent(existing -> {
                    throw new BusinessException(409, "学生已在班级中");
                });

        ClassStudent classStudent = new ClassStudent();
        classStudent.setClassId(classId);
        classStudent.setStudentId(studentId);
        classStudent.setJoinedAt(LocalDateTime.now());
        classStudent.setStatus("ACTIVE");
        return ApiResponse.success(classStudentRepository.save(classStudent));
    }

    @PostMapping("/{classId}/foundation-classes/{foundationClassId}/students")
    public ApiResponse<Map<String, Object>> addFoundationClassStudents(@RequestHeader(value = "Authorization", required = false) String authorization, @PathVariable Long classId, @PathVariable Long foundationClassId) {
        requireOpenClass(authorization, classId);
        List<FoundationStudent> students = foundationDataService.studentsInFoundationClass(foundationClassId);
        int added = 0;
        int skipped = 0;
        for (FoundationStudent foundationStudent : students) {
            Long studentId = foundationDataService.resolveOrCreateStudentUser(foundationStudent.getId()).getId();
            if (classStudentRepository.findByClassIdAndStudentIdAndDeletedFalse(classId, studentId).isPresent()) {
                skipped++;
                continue;
            }
            ClassStudent relation = new ClassStudent();
            relation.setClassId(classId);
            relation.setStudentId(studentId);
            relation.setJoinedAt(LocalDateTime.now());
            relation.setStatus("ACTIVE");
            classStudentRepository.save(relation);
            added++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("addedCount", added);
        result.put("skippedCount", skipped);
        result.put("totalCount", students.size());
        return ApiResponse.success(result);
    }

    @GetMapping("/{classId}/students")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApiResponse<PageResult<ClassStudent>> listStudents(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer pageSize
    ) {
        findTeacherClass(classId, parseUserId(authorization));
        var window = RosterWindow.of(page, pageSize);
        long total = classStudentRepository.distinctStudents(List.of(classId));
        List<ClassStudent> records = window.beyond(total) ? List.of()
                : classStudentRepository.pageMembers(classId, window.request());
        return ApiResponse.success(window.result(records, total));
    }

    @PutMapping("/{classId}")
    public ApiResponse<Map<String, Object>> updateClass(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId,
            @RequestBody UpdateClassRequest request
    ) {
        Long teacherId = parseUserId(authorization);
        TeachingClass teachingClass = findTeacherClass(classId, teacherId);
        if (request.className() != null) {
            teachingClass.setClassName(request.className());
        }
        if (request.semester() != null) {
            teachingClass.setSemester(request.semester());
        }
        if (request.courseName() != null || request.courseCode() != null || request.department() != null
                || request.credit() != null || request.hours() != null || request.examType() != null
                || request.teacher() != null || request.prerequisite() != null || request.textbook() != null
                || request.courseDescription() != null || request.coverUrl() != null
                || request.catalogNodes() != null) {
            java.util.Map<String, Object> existing = parseCourseInfoJson(teachingClass.getCourseInfoJson());
            if (request.courseName() != null) {
                var old = PythonCourse.normalize((String) existing.get("courseName"));
                if (old != null && !old.equals(PythonCourse.TITLE)) {
                    throw new BusinessException(409, "历史课程不能改为当前课程");
                }
                existing.put("courseName", PythonCourse.require(request.courseName()));
                existing.put("courseKey", PythonCourse.key(teacherId));
            }
            if (request.courseCode() != null) existing.put("courseCode", request.courseCode());
            if (request.department() != null) existing.put("department", request.department());
            if (request.credit() != null) existing.put("credit", request.credit());
            if (request.hours() != null) existing.put("hours", request.hours());
            if (request.examType() != null) existing.put("examType", request.examType());
            if (request.teacher() != null) existing.put("teacher", request.teacher());
            if (request.prerequisite() != null) existing.put("prerequisite", request.prerequisite());
            if (request.textbook() != null) existing.put("textbook", request.textbook());
            if (request.courseDescription() != null) existing.put("description", request.courseDescription());
            if (request.coverUrl() != null) existing.put("coverUrl", request.coverUrl());
            if (request.catalogNodes() != null) existing.put("catalogNodes", request.catalogNodes());
            teachingClass.setCourseInfoJson(RequestMaps.json(existing));
        }
        if (request.startDate() != null) {
            teachingClass.setStartDate(request.startDate());
        }
        if (request.endDate() != null) {
            teachingClass.setEndDate(request.endDate());
        }
        return ApiResponse.success(toClassSummary(teachingClassRepository.save(teachingClass)));
    }

    @DeleteMapping("/{classId}")
    public ApiResponse<Void> deleteClass(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId
    ) {
        Long teacherId = parseUserId(authorization);
        TeachingClass teachingClass = findTeacherClass(classId, teacherId);
        var courses = TeacherCourseAccess.group(teachingClassRepository.findByTeacherIdAndDeletedFalse(teacherId));
        if (courses.stream().anyMatch(course -> course.id().equals(classId))) {
            throw new BusinessException(409, "首个教学班承载课程目录和图谱，请修改班名并保留该班");
        }
        teachingClass.setDeleted(true);
        teachingClassRepository.save(teachingClass);
        return ApiResponse.success();
    }

    @PutMapping("/{classId}/archive")
    public ApiResponse<Map<String, Object>> archiveClass(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId
    ) {
        Long teacherId = parseUserId(authorization);
        TeachingClass teachingClass = findTeacherClass(classId, teacherId);
        teachingClass.setStatus("ARCHIVED");
        return ApiResponse.success(toClassSummary(teachingClassRepository.save(teachingClass)));
    }

    @DeleteMapping("/{classId}/students/{studentId}")
    public ApiResponse<Void> removeStudent(@RequestHeader(value = "Authorization", required = false) String authorization, @PathVariable Long classId, @PathVariable Long studentId) {
        requireOpenClass(authorization, classId);
        ClassStudent classStudent = classStudentRepository.findByClassIdAndStudentIdAndDeletedFalse(classId, studentId)
                .orElseThrow(() -> new BusinessException(404, "学生不在该班级中"));
        classStudent.setDeleted(true);
        classStudentRepository.save(classStudent);
        return ApiResponse.success();
    }

    @PostMapping("/join")
    public ApiResponse<TeachingClass> joinByInviteCode(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody JoinClassRequest request
    ) {
        String inviteCode = request.inviteCode();
        if (inviteCode == null || inviteCode.isBlank()) {
            throw new BusinessException(400, "邀请码不能为空");
        }

        TeachingClass teachingClass = teachingClassRepository.findByInviteCodeAndDeletedFalse(inviteCode)
                .orElseThrow(() -> new BusinessException(404, "邀请码无效或班级不存在"));

        if (!"OPEN".equals(teachingClass.getStatus())) {
            throw new BusinessException(400, "该班级已关闭，无法加入");
        }

        Long studentId = parseUserId(authorization);
        userRepository.findByIdAndDeletedFalse(studentId)
                .filter(user -> "STUDENT".equals(user.getUserType()))
                .orElseThrow(() -> new BusinessException(404, "学生不存在"));

        classStudentRepository.findByClassIdAndStudentIdAndDeletedFalse(teachingClass.getId(), studentId)
                .ifPresent(existing -> {
                    throw new BusinessException(409, "你已在该班级中");
                });

        ClassStudent classStudent = new ClassStudent();
        classStudent.setClassId(teachingClass.getId());
        classStudent.setStudentId(studentId);
        classStudent.setJoinedAt(LocalDateTime.now());
        classStudent.setStatus("ACTIVE");
        classStudentRepository.save(classStudent);

        return ApiResponse.success(teachingClass);
    }

    @GetMapping("/student")
    public ApiResponse<List<Map<String, Object>>> getStudentClasses(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        Long studentId = parseUserId(authorization);
        List<Map<String, Object>> result = new ArrayList<>();
        for (var enrollment : classStudentRepository.enrolledClasses(studentId)) {
            TeachingClass tc = enrollment.getClassroom();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", tc.getId());
            item.put("teacherId", tc.getTeacherId());
            item.put("className", tc.getClassName());
            item.put("semester", tc.getSemester());
            item.put("courseInfoJson", tc.getCourseInfoJson());
            item.put("startDate", tc.getStartDate());
            item.put("endDate", tc.getEndDate());
            item.put("status", tc.getStatus());
            item.put("inviteCode", tc.getInviteCode());
            item.put("classType", tc.getClassType());
            item.put("teacherName", enrollment.getTeacherName() == null
                    ? "教师 " + tc.getTeacherId() : enrollment.getTeacherName());
            result.add(item);
        }
        return ApiResponse.success(result);
    }

    private Long resolveStudentId(AddClassStudentRequest request) {
        if (request != null && request.foundationStudentId() != null) {
            return foundationDataService.resolveOrCreateStudentUser(request.foundationStudentId()).getId();
        }
        Long studentId = request == null ? null : request.studentId();
        if (studentId == null) {
            throw new BusinessException(400, "请选择学生");
        }
        userRepository.findByIdAndDeletedFalse(studentId)
                .filter(user -> "STUDENT".equals(user.getUserType()))
                .orElseThrow(() -> new BusinessException(404, "学生不存在"));
        return studentId;
    }
    static Long requireTeacherAccount(UserRepository users, String authorization) {
        Long id = parseUserId(authorization);
        users.findByIdAndDeletedFalse(id)
                .filter(user -> "TEACHER".equals(user.getUserType()) && "ENABLED".equals(user.getStatus()))
                .orElseThrow(() -> new BusinessException(403, "请使用有效的教师账号"));
        return id;
    }

    private static Long parseUserId(String authorization) {
        if (authorization == null || !authorization.matches("Bearer user-[0-9]{1,18}")) {
            throw new BusinessException(401, "未登录或登录已过期");
        }
        return Long.valueOf(authorization.substring("Bearer user-".length()));
    }

    private TeachingClass findTeacherClass(Long classId, Long teacherId) {
        return teachingClassRepository.findById(classId)
                .filter(tc -> !Boolean.TRUE.equals(tc.getDeleted()))
                .filter(tc -> teacherId.equals(tc.getTeacherId()))
                .orElseThrow(() -> new BusinessException(404, "班级不存在"));
    }

    private Map<String,Object> toClassSummary(TeachingClass teachingClass) {
        return toClassSummary(teachingClass,resolveTeacherName(teachingClass.getTeacherId()),
                classStudentRepository.distinctStudents(List.of(teachingClass.getId())));
    }

    private Map<String, Object> toClassSummary(TeachingClass teachingClass, String teacherName, long count) {
        LinkedHashMap<String, Object> summary = new LinkedHashMap<>();
        Map<String, Object> courseInfo = parseCourseInfoJson(teachingClass.getCourseInfoJson());
        courseInfo.put("teacher", teacherName);
        if (courseInfo.get("courseName") instanceof String name
                && PythonCourse.TITLE.equals(PythonCourse.normalize(name))) {
            courseInfo.put("courseKey", PythonCourse.key(teachingClass.getTeacherId()));
            courseInfo.put("courseName", PythonCourse.TITLE);
        }
        summary.put("id", teachingClass.getId());
        summary.put("teacherId", teachingClass.getTeacherId());
        summary.put("teacherName", teacherName);
        summary.put("className", teachingClass.getClassName());
        summary.put("semester", teachingClass.getSemester());
        summary.put("courseInfoJson", teachingClass.getCourseInfoJson());
        summary.put("courseInfo", courseInfo);
        summary.put("startDate", teachingClass.getStartDate());
        summary.put("endDate", teachingClass.getEndDate());
        summary.put("status", teachingClass.getStatus());
        summary.put("inviteCode", teachingClass.getInviteCode());
        summary.put("createdAt", teachingClass.getCreatedAt());
        summary.put("studentCount",Math.toIntExact(count));
        return summary;
    }

    private String generateInviteCode() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private String resolveTeacherName(Long teacherId) {
        if (teacherId == null) {
            return "";
        }
        return userRepository.findByIdAndDeletedFalse(teacherId)
                .map(user -> user.getRealName() != null && !user.getRealName().isBlank() ? user.getRealName() : user.getUsername())
                .orElse("教师 " + teacherId);
    }

    @SuppressWarnings("unchecked")
    private java.util.Map<String, Object> parseCourseInfoJson(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> info = COURSE_INFO.readValue(json, LinkedHashMap.class);
            return info == null ? new LinkedHashMap<>() : info;
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String buildCourseInfoJson(
            String courseName,
            String courseCode,
            String department,
            Integer credit,
            Integer hours,
            String examType,
            String teacher,
            String prerequisite,
            String textbook,
            String description,
            String coverUrl,
            Long teacherId
    ) {
        LinkedHashMap<String, Object> info = new LinkedHashMap<>();
        info.put("courseKey", PythonCourse.key(teacherId));
        if (courseName != null) info.put("courseName", courseName);
        if (courseCode != null) info.put("courseCode", courseCode);
        if (department != null) info.put("department", department);
        if (credit != null) info.put("credit", credit);
        if (hours != null) info.put("hours", hours);
        if (examType != null) info.put("examType", examType);
        if (teacher != null) info.put("teacher", teacher);
        if (prerequisite != null) info.put("prerequisite", prerequisite);
        if (textbook != null) info.put("textbook", textbook);
        if (description != null) info.put("description", description);
        if (coverUrl != null) info.put("coverUrl", coverUrl);
        return RequestMaps.json(info);
    }
}
