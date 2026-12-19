package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.teaching.dto.TeachingRequests.TaskKnowledgeSelection;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.service.KnowledgeLinkService;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import org.springframework.web.bind.annotation.*;

/** Preflight for the publishing group. The actual publisher must check again on write. */
@RestController
@RequestMapping("/api/knowledge")
public class TaskKnowledgeController {
    private final KnowledgeLinkService links;
    private final TeacherCourseAccess access;

    public TaskKnowledgeController(KnowledgeLinkService links, TeacherCourseAccess access) {
        this.links = links;
        this.access = access;
    }

    @PostMapping("/validate-task")
    public ApiResponse<TaskKnowledgeSelection> validate(@RequestHeader(value = "Authorization", required = false) String auth,
                                           @RequestBody TaskKnowledgeSelection request) {
        access.requireTeacher(auth, request.courseId());
        if (request.classId() == null || !request.courseId().equals(links.courseOf(request.classId())))
            throw new BusinessException(400, "任务教学班与课程不匹配");
        return ApiResponse.success(new TaskKnowledgeSelection(request.courseId(), request.classId(),
                links.validateNodes(request.courseId(), request.knowledgeNodeIds(), true)));
    }
}
