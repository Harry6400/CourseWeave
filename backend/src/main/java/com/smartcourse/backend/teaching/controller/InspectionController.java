package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.inspection.PrivacyScan;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.util.List;
import java.util.concurrent.Semaphore;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/classes/{courseId}/studio/v1/{classId}/inspection")
public class InspectionController {
    private final TeacherCourseAccess access;
    private final Semaphore permits = new Semaphore(2);

    public InspectionController(TeacherCourseAccess access) {
        this.access = access;
    }

    @PostMapping
    public ApiResponse<List<PrivacyScan.SheetReport>> inspect(
            @RequestHeader(value="Authorization", required=false) String auth,
            @PathVariable Long courseId, @PathVariable Long classId, @RequestParam("file") MultipartFile file) {
        var course = access.course(access.teacherId(auth), courseId);
        if (course.members().stream().noneMatch(c -> classId.equals(c.getId())))
            throw new BusinessException(403, "请选择本课程的教学班");
        if (file.isEmpty() || file.getSize() > 1_000_000)
            throw new BusinessException(400, "请选择 1 MB 以内的非空工作簿");
        if (!permits.tryAcquire()) throw new BusinessException(429, "预检繁忙，请稍后重试");
        try {
            return ApiResponse.success(PrivacyScan.workbook(file.getBytes()));
        } catch (Exception invalid) {
            throw new BusinessException(400, "无法读取 XLSX，请检查格式或拆成更小的文件");
        } finally {
            permits.release();
        }
    }
}
