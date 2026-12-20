package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.PageResult;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateTeacherStudentRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateTeacherStudentRequest;
import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.FoundationStudent;
import com.smartcourse.backend.entity.StudentProfile;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import com.smartcourse.backend.repository.StudentProfileRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.service.FoundationDataService;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.smartcourse.backend.teaching.service.RosterAccess;
import com.smartcourse.backend.teaching.service.StudentMembershipService;
import com.smartcourse.backend.teaching.roster.RosterRow;
import com.smartcourse.backend.teaching.roster.RosterWindow;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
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
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/teacher/students")
public class TeacherStudentController {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final TeachingClassRepository teachingClassRepository;
    private final ClassStudentRepository classStudentRepository;
    private final UserRepository userRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final StudentMembershipService enrollment;
    private final RosterAccess access;
    private final FoundationDataService foundationDataService;

    public TeacherStudentController(
            TeachingClassRepository teachingClassRepository,
            ClassStudentRepository classStudentRepository,
            UserRepository userRepository,
            StudentProfileRepository studentProfileRepository,
            StudentMembershipService enrollment, RosterAccess access,
            FoundationDataService foundationDataService
    ) {
        this.teachingClassRepository = teachingClassRepository;
        this.classStudentRepository = classStudentRepository;
        this.userRepository = userRepository;
        this.studentProfileRepository = studentProfileRepository;
        this.enrollment = enrollment;
        this.access = access;
        this.foundationDataService = foundationDataService;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApiResponse<PageResult<Map<String, Object>>> listStudents(String authorization, Integer page,
            Integer pageSize, String keyword, Long classId, String major) {
        return listStudents(authorization, page, pageSize, keyword, classId, major, false);
    }

    @GetMapping
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ApiResponse<PageResult<Map<String, Object>>> listStudents(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(required = false) Long classId,
            @RequestParam(defaultValue = "") String major,
            @RequestParam(defaultValue = "false") boolean allCourses
    ) {
        var window = RosterWindow.of(page, pageSize);
        var classes = rosterClasses(authorization, classId, allCourses);
        if (classes.isEmpty()) return ApiResponse.success(window.result(List.of(), 0));
        var ids = List.copyOf(classes.keySet());
        if ((keyword != null && !keyword.isBlank()) || (major != null && !major.isBlank())) {
            // 筛选针对按档案优先级拼装的展示值，班名条件需在合并之前应用。
            var filtered = mergeRoster(classStudentRepository.rosterRows(ids), classes, keyword, major);
            return ApiResponse.success(window.result(window.slice(filtered), filtered.size()));
        }
        long total = classStudentRepository.distinctStudents(ids);
        if (window.beyond(total)) return ApiResponse.success(window.result(List.of(), total));
        var studentIds = classStudentRepository.studentIds(ids, window.request());
        var students = mergeRoster(classStudentRepository.rosterPage(ids, studentIds), classes, "", "");
        return ApiResponse.success(window.result(students, total));
    }

    private Map<Long, TeachingClass> rosterClasses(String authorization, Long classId, boolean allCourses) {
        var owned = access.visibleClasses(authorization);
        var scope = !allCourses && classId == null ? defaultRooms(owned) : owned;
        return scope.stream().filter(tc -> classId == null || classId.equals(tc.getId()))
                .collect(Collectors.toMap(TeachingClass::getId, tc -> tc, (a, b) -> a, LinkedHashMap::new));
    }

    // Keep the Python workbench scoped to its course. Older clients can still select any owned class by ID.
    private List<TeachingClass> defaultRooms(List<TeachingClass> owned) {
        var python = owned.stream().filter(TeacherCourseAccess::pythonClass).toList();
        return python.isEmpty() ? owned : python;
    }

    @GetMapping("/search-all")
    public ApiResponse<List<Map<String, Object>>> searchAllStudents(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(defaultValue = "") String keyword
    ) {
        access.requireTeacher(authorization);
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> results = foundationDataService.activeStudents().stream()
                .map(foundationDataService::studentSummary)
                .filter(item -> normalizedKeyword.isBlank() || String.join(" ",
                        stringValue(item.get("name")),
                        stringValue(item.get("studentNo")),
                        stringValue(item.get("email")),
                        stringValue(item.get("school")),
                        stringValue(item.get("college")),
                        stringValue(item.get("major")),
                        stringValue(item.get("adminClassName"))
                ).toLowerCase(Locale.ROOT).contains(normalizedKeyword))
                .toList();
        return ApiResponse.success(results);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ResponseEntity<byte[]> exportStudents(String authorization, String keyword, Long classId, String major) {
        return exportStudents(authorization, keyword, classId, major, false);
    }

    @GetMapping(value = "/export", produces = "text/csv;charset=UTF-8")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ResponseEntity<byte[]> exportStudents(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(required = false) Long classId,
            @RequestParam(defaultValue = "") String major,
            @RequestParam(defaultValue = "false") boolean allCourses
    ) {
        var classes = rosterClasses(authorization, classId, allCourses);
        var students = classes.isEmpty() ? List.<Map<String, Object>>of()
                : mergeRoster(classStudentRepository.rosterRows(List.copyOf(classes.keySet())), classes, keyword, major);
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("姓名", "学号", "邮箱", "学校", "学院", "专业", "班级", "加入时间", "状态", "最近登录"));
        for (Map<String, Object> student : students) {
            rows.add(List.of(
                    stringValue(student.get("name")),
                    stringValue(student.get("studentNo")),
                    stringValue(student.get("email")),
                    stringValue(student.get("school")),
                    stringValue(student.get("college")),
                    stringValue(student.get("major")),
                    stringValue(student.get("className")),
                    stringValue(student.get("joinedAt")),
                    stringValue(student.get("status")),
                    stringValue(student.get("lastLogin"))
            ));
        }
        return csvResponse("students.csv", rows);
    }

    private List<Map<String, Object>> mergeRoster(List<RosterRow> rows, Map<Long, TeachingClass> classes,
                                                    String keyword, String major) {
        List<Map<String, Object>> students = new ArrayList<>();
        for (var row : rows) {
            var classroom = classes.get(row.relation().getClassId());
            if (classroom == null) continue;
            var item = studentItem(row, classroom);
            if (matchesFilters(item, keyword, major)) students.add(item);
        }
        return deduplicateStudents(students);
    }

    private Map<String, Object> studentRecord(String authorization, Long classId, Long studentId) {
        var rooms = rosterClasses(authorization, classId, true);
        if (!rooms.isEmpty()) {
            var rows = classStudentRepository.rosterPage(List.copyOf(rooms.keySet()), List.of(studentId));
            var students = mergeRoster(rows, rooms, "", "");
            if (!students.isEmpty()) return students.get(0);
        }
        throw new BusinessException(404, "学生不在当前教师班级中");
    }

    @GetMapping(value = "/import-template", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<byte[]> downloadImportTemplate() {
        return csvResponse("student-import-template.csv", List.of(
                List.of("姓名", "学号", "邮箱", "学校", "学院", "专业", "班级")
        ));
    }

    @Transactional
    public ApiResponse<Map<String, Object>> importStudents(String authorization, Long classId, MultipartFile file)
            throws java.io.IOException {
        return importStudents(authorization, classId, file, false);
    }

    @Transactional
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Map<String, Object>> importStudents(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(value = "classId", required = false) Long classId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean allCourses
    ) throws java.io.IOException {
        Long teacherId = access.requireTeacher(authorization);
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "导入文件不能为空");
        }

        String content;
        try {
            content = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                    .decode(java.nio.ByteBuffer.wrap(file.getBytes())).toString()
                .replaceFirst("^\uFEFF", "");
        } catch (java.nio.charset.CharacterCodingException ex) {
            throw new BusinessException(400, "请上传 UTF-8 编码的 CSV 名单");
        }
        List<List<String>> rows = parseCsv(content);
        if (rows.size() <= 1) {
            throw new BusinessException(400, "导入文件没有学生数据");
        }

        Map<String, Integer> headers = headerIndex(rows.get(0));
        if (!headers.keySet().containsAll(List.of("姓名", "学号")) || (classId == null && !headers.containsKey("班级"))) {
            throw new BusinessException(400, "请按模板填写姓名、学号与班级");
        }
        TeachingClass selectedClass = classId == null ? null : access.lockOpenClass(teacherId, classId);
        // Lock named targets in a stable order. Recheck the actual class name under the lock.
        var names = rows.stream().skip(1).map(row -> csvCell(row, headers, "班级")).collect(Collectors.toSet());
        var byName = new LinkedHashMap<String, List<TeachingClass>>();
        if (selectedClass == null) {
            var owned = access.visibleClasses(authorization);
            var candidates = (allCourses ? owned : defaultRooms(owned)).stream()
                    .filter(tc -> names.contains(tc.getClassName().strip()))
                    .toList();
            for (TeachingClass tc : candidates) {
                TeachingClass locked = access.ownedClass(teacherId, tc.getId(), true);
                byName.computeIfAbsent(locked.getClassName().strip(), key -> new ArrayList<>()).add(locked);
            }
        }
        int success = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        for (int rowIndex = 1; rowIndex < rows.size(); rowIndex++) {
            List<String> row = rows.get(rowIndex);
            if (row.stream().allMatch(String::isBlank)) continue;
            String label = csvCell(row, headers, "班级");
            TeachingClass target = selectedClass;
            try {
                if (target == null) {
                    var matches = byName.getOrDefault(label, List.of());
                    if (matches.size() != 1) throw new BusinessException(400, "班级不存在或有重名，请从目标班级导入");
                    target = matches.get(0);
                    if (!"OPEN".equals(target.getStatus())) throw new BusinessException(409, "班级已关闭");
                } else if (!label.isBlank() && !target.getClassName().strip().equals(label)) {
                    throw new BusinessException(400, "名单中的班级与目标班级不符");
                }
                enrollment.enroll(target, new CreateTeacherStudentRequest(
                        csvCell(row, headers, "姓名"), csvCell(row, headers, "学号"),
                        csvCell(row, headers, "邮箱"), csvCell(row, headers, "学校"),
                        csvCell(row, headers, "学院"), csvCell(row, headers, "专业"), target.getId(), null));
                success++;
            } catch (BusinessException ex) {
                skipped++;
                errors.add("第 " + (rowIndex + 1) + " 行" + ex.getMessage());
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("successCount", success);
        result.put("skippedCount", skipped);
        result.put("errors", errors.stream().limit(20).toList());
        return ApiResponse.success(result);
    }
    @Transactional
    @PostMapping
    public ApiResponse<Map<String, Object>> createStudent(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody CreateTeacherStudentRequest request
    ) {
        Long teacherId = access.requireTeacher(authorization);
        TeachingClass target = access.lockOpenClass(teacherId, request.classId());
        ClassStudent membership = enrollment.enroll(target, request);
        return ApiResponse.success(studentRecord(authorization, target.getId(), membership.getStudentId()));
    }

    @GetMapping("/{studentId}")
    public ApiResponse<Map<String, Object>> getStudent(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long studentId
    ) {
        return ApiResponse.success(studentRecord(authorization, null, studentId));
    }

    @Transactional
    @PutMapping("/{studentId}")
    public ApiResponse<Map<String, Object>> updateStudent(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long studentId,
            @RequestBody UpdateTeacherStudentRequest request
    ) {
        Long teacherId = access.requireTeacher(authorization);
        teacherStudentRelation(teacherId, studentId)
                .orElseThrow(() -> new BusinessException(404, "学生不在当前教师班级中"));
        for (var membership : classStudentRepository.findByStudentIdAndDeletedFalse(studentId)) {
            if (teachingClassRepository.findById(membership.getClassId())
                    .filter(tc -> !tc.getDeleted() && !teacherId.equals(tc.getTeacherId())).isPresent()) {
                throw new BusinessException(409, "该学生同时由其他教师授课，不能直接修改共享档案");
            }
        }
        User user = enrollment.existingUser(studentId);

        if (request.name() != null && request.name().isBlank()) throw new BusinessException(400, "姓名不能为空");
        if (request.name() != null) {
            user.setRealName(request.name().trim());
        }
        if (request.email() != null) {
            user.setEmail(request.email().trim());
        }
        userRepository.save(user);

        StudentProfile profile = studentProfileRepository.findByUserIdAndDeletedFalse(studentId)
                .orElseThrow(() -> new BusinessException(404, "学生资料不存在"));
        if (request.school() != null && request.school().isBlank()) throw new BusinessException(400, "学校不能为空");
        if (request.school() != null) {
            profile.setSchool(request.school().trim());
        }
        if (request.college() != null) {
            profile.setDepartment(request.college().trim());
        }
        if (request.major() != null) {
            profile.setMajor(request.major().trim());
        }
        studentProfileRepository.save(profile);

        return getStudent(authorization, studentId);
    }

    @Transactional
    @DeleteMapping("/{studentId}")
    public ApiResponse<Void> removeStudentFromTeacherClasses(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false) Long classId,
            @PathVariable Long studentId
    ) {
        Long teacherId = access.requireTeacher(authorization);
        if (classId == null) {
            var ids = teachingClassRepository.findByTeacherIdAndDeletedFalse(teacherId).stream()
                    .filter(tc -> !"IMPORTED".equals(tc.getClassType()))
                    .map(TeachingClass::getId)
                    .filter(id -> classStudentRepository.findByClassIdAndStudentIdAndDeletedFalse(id, studentId).isPresent())
                    .toList();
            if (ids.isEmpty()) throw new BusinessException(404, "学生不在当前教师班级中");
            if (ids.size() > 1) throw new BusinessException(409, "该学生加入了多个班级，请先选择要移除的班级");
            classId = ids.get(0);
        }
        access.lockOpenClass(teacherId, classId);
        var membership = classStudentRepository.findByClassIdAndStudentIdAndDeletedFalse(classId, studentId)
                .orElseThrow(() -> new BusinessException(404, "学生不在该班级中"));
        membership.setDeleted(true);
        classStudentRepository.save(membership);
        return ApiResponse.success();
    }

    private Map<String, Object> studentItem(RosterRow row, TeachingClass teachingClass) {
        ClassStudent relation = row.relation();
        StudentProfile profile = row.profile();
        FoundationStudent foundation = row.foundation();
        String studentNo = firstNonBlank(profile == null ? "" : profile.getStudentNo(), row.username());
        // A bound account may already have a corrected profile. Unbound library rows remain the
        // display source for legacy imports with only a matching student number.
        boolean bound = foundation != null && relation.getStudentId().equals(foundation.getBoundUserId());
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", relation.getStudentId());
        item.put("foundationStudentId", foundation == null ? null : foundation.getId());
        item.put("name", firstNonBlank(preferred(bound, row.realName(), foundation == null ? null : foundation.getRealName()), row.username()));
        item.put("studentNo", firstNonBlank(foundation == null ? "" : foundation.getStudentNo(), studentNo));
        item.put("email", stringValue(row.email()));
        item.put("school", preferred(bound, profile == null ? null : profile.getSchool(), foundation == null ? null : foundation.getSchool()));
        item.put("college", preferred(bound, profile == null ? null : profile.getDepartment(), foundation == null ? null : foundation.getCollege()));
        item.put("major", preferred(bound, profile == null ? null : profile.getMajor(), foundation == null ? null : foundation.getMajor()));
        item.put("classId", teachingClass == null ? null : teachingClass.getId());
        item.put("className", teachingClass == null ? "" : teachingClass.getClassName());
        item.put("joinedAt", relation.getJoinedAt() == null ? "" : relation.getJoinedAt().format(DATE_TIME_FORMATTER));
        item.put("status", relation.getStatus());
        item.put("accountStatus", row.accountStatus());
        item.put("lastLogin", row.lastLoginAt() == null ? "" : row.lastLoginAt().format(DATE_TIME_FORMATTER));
        return item;
    }

    private List<Map<String, Object>> deduplicateStudents(List<Map<String, Object>> students) {
        var merged = new LinkedHashMap<Long, Map<String, Object>>();
        var names = new LinkedHashMap<Long, Map<Long, String>>();
        for (var student : students) {
            Long id = (Long) student.get("id");
            merged.putIfAbsent(id, student);
            names.computeIfAbsent(id, ignored -> new LinkedHashMap<>())
                    .put((Long) student.get("classId"), stringValue(student.get("className")));
        }
        merged.forEach((id, student) -> {
            var classes = names.get(id);
            student.put("classIds", List.copyOf(classes.keySet()));
            student.put("className", String.join("、", classes.values()));
        });
        return new ArrayList<>(merged.values());
    }

    private boolean matchesFilters(Map<String, Object> item, String keyword, String major) {
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        if (!normalizedKeyword.isBlank()) {
            String haystack = String.join(" ",
                    String.valueOf(item.getOrDefault("name", "")),
                    String.valueOf(item.getOrDefault("studentNo", "")),
                    String.valueOf(item.getOrDefault("email", "")),
                    String.valueOf(item.getOrDefault("school", "")),
                    String.valueOf(item.getOrDefault("college", "")),
                    String.valueOf(item.getOrDefault("className", ""))
            ).toLowerCase(Locale.ROOT);
            if (!haystack.contains(normalizedKeyword)) {
                return false;
            }
        }

        String normalizedMajor = major == null ? "" : major.trim();
        return normalizedMajor.isBlank() || normalizedMajor.equals(item.get("major"));
    }

    private Optional<ClassStudent> teacherStudentRelation(Long teacherId, Long studentId) {
        List<TeachingClass> classes = teachingClassRepository.findByTeacherIdAndDeletedFalse(teacherId);
        for (TeachingClass teachingClass : classes) {
            if ("IMPORTED".equals(teachingClass.getClassType())) continue;
            Optional<ClassStudent> relation = classStudentRepository.findByClassIdAndStudentIdAndDeletedFalse(teachingClass.getId(), studentId);
            if (relation.isPresent()) {
                return relation;
            }
        }
        return Optional.empty();
    }

    private String preferred(boolean bound, String current, String original) {
        return bound ? firstNonBlank(current, original) : firstNonBlank(original, current);
    }

    private String firstNonBlank(String... values) {
        if (values == null) return "";
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private ResponseEntity<byte[]> csvResponse(String filename, List<List<String>> rows) {
        StringBuilder builder = new StringBuilder("\uFEFF");
        for (List<String> row : rows) {
            builder.append(row.stream().map(this::csvEscape).collect(Collectors.joining(","))).append("\r\n");
        }
        byte[] body = builder.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename, java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(body);
    }

    private String csvEscape(String value) {
        String safe = value == null ? "" : value;
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private List<List<String>> parseCsv(String content) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < content.length(); i++) {
            char ch = content.charAt(i);
            if (ch == '\"' && quoted && i + 1 < content.length() && content.charAt(i + 1) == '\"') {
                cell.append('\"');
                i++;
            } else if (ch == '\"') {
                quoted = !quoted;
            } else if (ch == ',' && !quoted) {
                row.add(cell.toString().trim());
                cell.setLength(0);
            } else if ((ch == '\n' || ch == '\r') && !quoted) {
                if (ch == '\r' && i + 1 < content.length() && content.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(cell.toString().trim());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(ch);
            }
        }
        if (quoted) throw new BusinessException(400, "CSV 引号未闭合");
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString().trim());
            rows.add(row);
        }
        return rows;
    }

    private Map<String, Integer> headerIndex(List<String> headers) {
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            if (index.put(headers.get(i).trim(), i) != null) throw new BusinessException(400, "CSV 表头重复");
        }
        return index;
    }

    private String csvCell(List<String> row, Map<String, Integer> headers, String name) {
        Integer index = headers.get(name);
        if (index == null || index < 0 || index >= row.size()) {
            return "";
        }
        return row.get(index).trim();
    }
}
