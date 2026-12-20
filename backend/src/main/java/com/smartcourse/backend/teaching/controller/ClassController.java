package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.controller.RequestMaps;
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
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.service.FoundationDataService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.repository.CourseVideoRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.CourseMetadata;
import com.smartcourse.backend.teaching.service.KnowledgeLinkService;
import com.smartcourse.backend.teaching.service.RosterAccess;
import com.smartcourse.backend.teaching.service.StudentMembershipService;
import com.smartcourse.backend.teaching.service.PythonCourse;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import com.smartcourse.backend.teaching.roster.RosterWindow;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static com.smartcourse.backend.teaching.repository.TeachingClassRepository.courseNameOf;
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

    private final TeachingClassRepository teachingClassRepository;
    private final ClassStudentRepository classStudentRepository;
    private final UserRepository userRepository;
    private final FoundationDataService foundationDataService;

    private final RosterAccess access;
    private final StudentMembershipService enrollment;
    private final KnowledgeLinkService links;
    private final CourseResourceRepository resources;
    private final CourseVideoRepository videos;
    private final KnowledgeNodeRepository nodes;

    public ClassController(
            TeachingClassRepository teachingClassRepository,
            ClassStudentRepository classStudentRepository,
            UserRepository userRepository,
            FoundationDataService foundationDataService,
            RosterAccess access, StudentMembershipService enrollment, KnowledgeLinkService links,
            CourseResourceRepository resources, CourseVideoRepository videos, KnowledgeNodeRepository nodes
    ) {
        this.teachingClassRepository = teachingClassRepository;
        this.classStudentRepository = classStudentRepository;
        this.userRepository = userRepository;
        this.foundationDataService = foundationDataService;
        this.access = access;
        this.enrollment = enrollment;
        this.links = links;
        this.resources = resources;
        this.videos = videos;
        this.nodes = nodes;
    }

    @Transactional
    @PostMapping
    public ApiResponse<Map<String, Object>> createClass(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody CreateClassRequest request
    ) {
        Long teacherId = access.requireTeacher(authorization);
        lockOwner(teacherId);
        checkHours(request.credit(), request.hours());
        String name = requiredName(request.className(), "班级");
        String title = PythonCourse.normalize(requiredName(request.courseName(), "课程"));
        var siblings = courseClasses(teacherId, title);
        rejectDuplicateClass(siblings, name, null);
        String semester = request.semester() == null ? "" : request.semester().strip();
        if (!siblings.isEmpty() && semester.isEmpty()) semester = siblings.get(0).getSemester();
        if (semester.length() > 32) throw new BusinessException(400, "学期名称过长");
        TeachingClass teachingClass = new TeachingClass();
        teachingClass.setTeacherId(teacherId);
        teachingClass.setClassName(name);
        teachingClass.setSemester(semester);
        teachingClass.setCourseInfoJson(buildCourseInfoJson(
                title, request.courseCode(), request.department(),
                request.credit(), request.hours(), request.examType(),
                resolveTeacherName(teacherId), request.prerequisite(), request.textbook(),
                request.courseDescription(), request.coverUrl(), teacherId));
        teachingClass.setStartDate(request.startDate());
        teachingClass.setEndDate(request.endDate());
        checkDates(teachingClass);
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
        var classes = access.visibleClasses(authorization);
        var window = RosterWindow.of(page, pageSize);
        var selected = window.slice(classes);
        if (selected.isEmpty()) return ApiResponse.success(window.result(List.of(), classes.size()));
        var anchors = courseIds(classes);
        var counts = classSizes(selected.stream().map(TeachingClass::getId).toList());
        var teacherName = resolveTeacherName(selected.get(0).getTeacherId());
        var records = selected.stream()
                .map(tc -> toClassSummary(tc, anchors.get(tc.getId()), teacherName, counts.getOrDefault(tc.getId(), 0)))
                .toList();
        return ApiResponse.success(window.result(records, classes.size()));
    }

    private static Map<Long, Long> courseIds(List<TeachingClass> orderedClasses) {
        var ids = new LinkedHashMap<Long, Long>();
        for (var course : TeacherCourseAccess.group(orderedClasses)) {
            course.members().forEach(room -> ids.put(room.getId(), course.id()));
        }
        return ids;
    }

    @GetMapping("/imported")
    public ApiResponse<List<Map<String, Object>>> listImportedClasses(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        access.requireTeacher(authorization);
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
        var classes = access.visibleClasses(authorization);
        var room = classes.stream().filter(c -> c.getId().equals(classId)).findFirst()
                .orElseThrow(() -> new BusinessException(404, "班级不存在或无权操作"));
        return ApiResponse.success(toClassSummary(room, courseIds(classes).get(classId),
                resolveTeacherName(room.getTeacherId()), Math.toIntExact(classStudentRepository.distinctStudents(List.of(classId)))));
    }

    @Transactional
    @PostMapping("/{classId}/students")
    public ApiResponse<ClassStudent> addStudent(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId, @RequestBody AddClassStudentRequest request) {
        TeachingClass target = access.lockOpenClass(access.requireTeacher(authorization), classId);
        if (request == null || (request.foundationStudentId() == null) == (request.studentId() == null)) {
            throw new BusinessException(400, "请指定一个学生或基础学生记录");
        }
        var account = request.foundationStudentId() != null
                ? enrollment.foundationUser(request.foundationStudentId()) : enrollment.existingUser(request.studentId());
        return ApiResponse.success(enrollment.join(target, account));
    }

    @Transactional
    @PostMapping("/{classId}/foundation-classes/{foundationClassId}/students")
    public ApiResponse<Map<String, Object>> addFoundationClassStudents(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId, @PathVariable Long foundationClassId) {
        TeachingClass target = access.lockOpenClass(access.requireTeacher(authorization), classId);
        List<FoundationStudent> students = foundationDataService.studentsInFoundationClass(foundationClassId);
        int added = 0;
        int skipped = 0;
        for (FoundationStudent foundationStudent : students) {
            var account = enrollment.foundationUser(foundationStudent.getId());
            if (classStudentRepository.findByClassIdAndStudentIdAndDeletedFalse(classId, account.getId()).isPresent()) {
                skipped++;
                continue;
            }
            enrollment.join(target, account);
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
        if (access.visibleClasses(authorization).stream().noneMatch(tc -> tc.getId().equals(classId))) {
            throw new BusinessException(404, "班级不存在或无权操作");
        }
        var window = RosterWindow.of(page, pageSize);
        long total = classStudentRepository.distinctStudents(List.of(classId));
        List<ClassStudent> records = window.beyond(total) ? List.of()
                : classStudentRepository.pageMembers(classId, window.request());
        return ApiResponse.success(window.result(records, total));
    }

    @Transactional
    @PutMapping("/{classId}")
    public ApiResponse<Map<String, Object>> updateClass(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId,
            @RequestBody UpdateClassRequest request
    ) {
        Long teacherId = access.requireTeacher(authorization);
        lockOwner(teacherId);
        TeachingClass teachingClass = access.ownedClass(teacherId, classId, true);
        checkHours(request.credit(), request.hours());
        String previousTitle = courseNameOf(teachingClass);
        if (request.className() != null) {
            String name = requiredName(request.className(), "班级");
            rejectDuplicateClass(courseClasses(teacherId, previousTitle), name, classId);
            // Older classes may implicitly use their class name as the title.
            var info = CourseMetadata.read(teachingClass);
            info.put("courseName", previousTitle);
            teachingClass.setCourseInfoJson(RequestMaps.json(info));
            teachingClass.setClassName(name);
        }
        if (request.semester() != null) {
            if (request.semester().strip().length() > 32) throw new BusinessException(400, "学期名称过长");
            teachingClass.setSemester(request.semester().strip());
        }
        if (request.courseName() != null || request.courseCode() != null || request.department() != null
                || request.credit() != null || request.hours() != null || request.examType() != null
                || request.teacher() != null || request.prerequisite() != null || request.textbook() != null
                || request.courseDescription() != null || request.coverUrl() != null
                || request.catalogNodes() != null) {
            if (!classId.equals(teachingClassRepository.courseIdOf(teachingClass))) {
                throw new BusinessException(409, "请在课程管理中修改课程信息与目录");
            }
            var existing = CourseMetadata.read(teachingClass);
            if (request.courseName() != null) {
                String title = PythonCourse.normalize(requiredName(request.courseName(), "课程"));
                if (!title.equals(previousTitle)) {
                    if (PythonCourse.TITLE.equals(title) || PythonCourse.TITLE.equals(previousTitle)) {
                        throw new BusinessException(409, "当前课程与历史课程不能互相转换");
                    }
                    if (!courseClasses(teacherId, title).isEmpty()) throw new BusinessException(409, "已有同名课程");
                    for (var sibling : courseClasses(teacherId, previousTitle)) {
                        if (classId.equals(sibling.getId())) continue;
                        var siblingInfo = CourseMetadata.read(sibling);
                        siblingInfo.put("courseName", title);
                        sibling.setCourseInfoJson(RequestMaps.json(siblingInfo));
                    }
                }
                existing.put("courseName", title);
                if (PythonCourse.TITLE.equals(title)) existing.put("courseKey", PythonCourse.key(teacherId));
            }
            if (request.courseCode() != null) existing.put("courseCode", request.courseCode());
            if (request.department() != null) existing.put("department", request.department());
            if (request.credit() != null) existing.put("credit", request.credit());
            if (request.hours() != null) existing.put("hours", request.hours());
            if (request.examType() != null) existing.put("examType", request.examType());
            if (request.teacher() != null) existing.put("teacher", resolveTeacherName(teacherId));
            if (request.prerequisite() != null) existing.put("prerequisite", request.prerequisite());
            if (request.textbook() != null) existing.put("textbook", request.textbook());
            if (request.courseDescription() != null) existing.put("description", request.courseDescription());
            if (request.coverUrl() != null) existing.put("coverUrl", request.coverUrl());
            if (request.catalogNodes() != null) {
                links.validateCatalogUpdate(classId, request.catalogNodes());
                existing.put("catalogNodes", request.catalogNodes());
            }
            teachingClass.setCourseInfoJson(RequestMaps.json(existing));
        }
        if (request.startDate() != null) {
            teachingClass.setStartDate(request.startDate());
        }
        if (request.endDate() != null) {
            teachingClass.setEndDate(request.endDate());
        }
        checkDates(teachingClass);
        return ApiResponse.success(toClassSummary(teachingClassRepository.save(teachingClass)));
    }

    @Transactional
    @DeleteMapping("/{classId}")
    public ApiResponse<Void> deleteClass(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId
    ) {
        Long teacherId = access.requireTeacher(authorization);
        TeachingClass teachingClass = access.ownedClass(teacherId, classId, true);
        if (classId.equals(teachingClassRepository.courseIdOf(teachingClass))) {
            throw new BusinessException(409, "首个教学班承载课程目录和图谱，请修改班名并保留该班");
        }
        Object catalog = CourseMetadata.read(teachingClass).get("catalogNodes");
        if (!classStudentRepository.findByClassIdAndDeletedFalse(classId).isEmpty()
                || !resources.findByClassIdAndDeletedFalse(classId).isEmpty()
                || !videos.findByClassIdAndDeletedFalseOrderBySortOrderAsc(classId).isEmpty()
                || !nodes.findByCourseIdAndDeletedFalse(classId).isEmpty()
                || (catalog != null && !(catalog instanceof List<?> list && list.isEmpty()))) {
            throw new BusinessException(409, "该班仍有成员或教学内容，请先核对关联后再删除");
        }
        teachingClass.setDeleted(true);
        teachingClassRepository.save(teachingClass);
        return ApiResponse.success();
    }

    @Transactional
    @PutMapping("/{classId}/archive")
    public ApiResponse<Map<String, Object>> archiveClass(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId
    ) {
        Long teacherId = access.requireTeacher(authorization);
        TeachingClass teachingClass = access.ownedClass(teacherId, classId, true);
        teachingClass.setStatus("ARCHIVED");
        checkDates(teachingClass);
        return ApiResponse.success(toClassSummary(teachingClassRepository.save(teachingClass)));
    }

    @Transactional
    @DeleteMapping("/{classId}/students/{studentId}")
    public ApiResponse<Void> removeStudent(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long classId, @PathVariable Long studentId) {
        var room = access.ownedClass(access.requireTeacher(authorization), classId, true);
        if (!"OPEN".equals(room.getStatus())) throw new BusinessException(403, "教学班已归档，不允许移除成员");
        ClassStudent classStudent = classStudentRepository.findByClassIdAndStudentIdAndDeletedFalse(classId, studentId)
                .orElseThrow(() -> new BusinessException(404, "学生不在该班级中"));
        classStudent.setDeleted(true);
        classStudentRepository.save(classStudent);
        return ApiResponse.success();
    }

    @Transactional
    @PostMapping("/join")
    public ApiResponse<TeachingClass> joinByInviteCode(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody JoinClassRequest request
    ) {
        String inviteCode = request.inviteCode();
        if (inviteCode == null || inviteCode.isBlank()) {
            throw new BusinessException(400, "邀请码不能为空");
        }

        Long studentId = access.requireRole(authorization, "STUDENT");
        TeachingClass teachingClass = teachingClassRepository.findByInviteCodeAndDeletedFalse(inviteCode.strip())
                .filter(tc -> !"IMPORTED".equals(tc.getClassType()))
                .orElseThrow(() -> new BusinessException(404, "邀请码无效或班级不存在"));

        access.lockOpenClass(teachingClass.getTeacherId(), teachingClass.getId());

        enrollment.join(teachingClass, enrollment.existingUser(studentId));
        return ApiResponse.success(teachingClass);
    }

    @GetMapping("/student")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApiResponse<List<Map<String, Object>>> getStudentClasses(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        Long studentId = TeacherCourseAccess.userId(authorization);
        var enrollments = classStudentRepository.enrolledClasses(studentId);
        if (enrollments.isEmpty()) throw new BusinessException(403, "请使用有效的学生账号");
        // Course anchors are per teacher. Never return the other classes used to resolve them.
        var owners = new LinkedHashMap<Long, List<TeachingClass>>();
        for (var enrollment : enrollments) {
            var room = enrollment.getClassroom();
            if (room != null) owners.computeIfAbsent(room.getTeacherId(), k -> new ArrayList<>()).add(room);
        }
        var anchors = new LinkedHashMap<Long, Long>();
        owners.values().forEach(rows -> anchors.putAll(courseIds(rows)));
        List<Map<String, Object>> result = new ArrayList<>();
        for (var enrollment : enrollments) {
            if (!Boolean.TRUE.equals(enrollment.getEnrolled())) continue;
            TeachingClass tc = enrollment.getClassroom();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("courseId", anchors.get(tc.getId()));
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

    private void lockOwner(Long teacherId) {
        teachingClassRepository.lockCourseOwner(teacherId)
                .orElseThrow(() -> new BusinessException(403, "教师账号不可用"));
    }

    private List<TeachingClass> courseClasses(Long teacherId, String title) {
        return teachingClassRepository.findByTeacherIdAndDeletedFalse(teacherId).stream()
                .filter(tc -> !"IMPORTED".equals(tc.getClassType()) && title.equals(courseNameOf(tc)))
                .toList();
    }

    private static String requiredName(String value, String kind) {
        if (value == null || value.isBlank() || value.strip().length() > 128) {
            throw new BusinessException(400, kind + "名称应为 1 到 128 个字符");
        }
        return value.strip();
    }

    private static void rejectDuplicateClass(List<TeachingClass> siblings, String name, Long exceptId) {
        if (siblings.stream().anyMatch(tc -> !tc.getId().equals(exceptId) && tc.getClassName().strip().equals(name))) {
            throw new BusinessException(409, "该课程下已有同名教学班");
        }
    }

    private static void checkHours(Integer credit, Integer hours) {
        if ((credit != null && credit <= 0) || (hours != null && hours <= 0)) {
            throw new BusinessException(400, "学分和学时应为正整数");
        }
    }

    private static void checkDates(TeachingClass item) {
        if (item.getStartDate() != null && item.getEndDate() != null && item.getEndDate().isBefore(item.getStartDate())) {
            throw new BusinessException(400, "结束日期不能早于开始日期");
        }
    }

    private Map<Long, Integer> classSizes(List<Long> ids) {
        Map<Long, Integer> sizes = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            classStudentRepository.studentCounts(ids).forEach(row -> sizes.put(row.getGroupId(), Math.toIntExact(row.getAmount())));
        }
        return sizes;
    }

    private Map<String, Object> toClassSummary(TeachingClass teachingClass) {
        Long id = teachingClass.getId();
        return toClassSummary(teachingClass, teachingClassRepository.courseIdOf(teachingClass),
                resolveTeacherName(teachingClass.getTeacherId()), classSizes(List.of(id)).getOrDefault(id, 0));
    }

    private Map<String, Object> toClassSummary(TeachingClass teachingClass, Long courseId, String teacherName, int studentCount) {
        LinkedHashMap<String, Object> summary = new LinkedHashMap<>();
        Map<String, Object> courseInfo = CourseMetadata.forDisplay(teachingClass);
        courseInfo.put("teacher", teacherName);
        if (TeacherCourseAccess.pythonClass(teachingClass)) {
            courseInfo.put("courseKey", PythonCourse.key(teachingClass.getTeacherId()));
            courseInfo.put("courseName", PythonCourse.TITLE);
        }
        summary.put("id", teachingClass.getId());
        summary.put("courseId", courseId);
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
        summary.put("studentCount", studentCount);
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
        if (courseName != null) info.put("courseName", courseName);
        if (PythonCourse.TITLE.equals(courseName)) info.put("courseKey", PythonCourse.key(teacherId));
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
