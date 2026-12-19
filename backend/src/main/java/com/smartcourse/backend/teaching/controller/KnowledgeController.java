package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeEdgeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateKnowledgeEdgeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import com.smartcourse.backend.teaching.service.KnowledgeGraphService;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
@RequestMapping("/api/knowledge")
public class KnowledgeController {

    private final KnowledgeNodeRepository knowledgeNodeRepository;
    private final KnowledgeEdgeRepository knowledgeEdgeRepository;
    private final TeachingClassRepository teachingClassRepository;
    private final TeacherCourseAccess access;
    private final KnowledgeGraphService graph;

    public KnowledgeController(
            KnowledgeNodeRepository knowledgeNodeRepository,
            KnowledgeEdgeRepository knowledgeEdgeRepository,
            TeachingClassRepository teachingClassRepository,
            TeacherCourseAccess access,
            KnowledgeGraphService graph
    ) {
        this.knowledgeNodeRepository = knowledgeNodeRepository;
        this.knowledgeEdgeRepository = knowledgeEdgeRepository;
        this.teachingClassRepository = teachingClassRepository;
        this.access = access;
        this.graph = graph;
    }

    @PostMapping("/nodes")
    public ApiResponse<KnowledgeNode> createNode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody CreateKnowledgeNodeRequest request) {
        return ApiResponse.success(graph.createNode(auth, request));
    }

    @PostMapping("/edges")
    public ApiResponse<KnowledgeEdge> createEdge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody CreateKnowledgeEdgeRequest request) {
        return ApiResponse.success(graph.createEdge(auth, request));
    }

    @GetMapping("/graph")
    public ApiResponse<Map<String, Object>> graph(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId) {
        access.requireTeacher(auth, courseId);
        List<KnowledgeNode> nodes = knowledgeNodeRepository.findByCourseIdAndDeletedFalse(courseId);
        return ApiResponse.success(Map.of("nodes", nodes, "edges", knowledgeEdgeRepository.activeInCourse(courseId)));
    }

    @PutMapping("/nodes/{nodeId}")
    public ApiResponse<KnowledgeNode> updateNode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long nodeId, @RequestBody UpdateKnowledgeNodeRequest request) {
        return ApiResponse.success(graph.updateNode(auth, nodeId, request));
    }

    @DeleteMapping("/nodes/{nodeId}")
    public ApiResponse<Void> deleteNode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long nodeId) {
        graph.deleteNode(auth, nodeId);
        return ApiResponse.success();
    }

    @PutMapping("/edges/{edgeId}")
    public ApiResponse<KnowledgeEdge> updateEdge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long edgeId, @RequestBody UpdateKnowledgeEdgeRequest request) {
        return ApiResponse.success(graph.updateEdge(auth, edgeId, request));
    }

    @DeleteMapping("/edges/{edgeId}")
    public ApiResponse<Void> deleteEdge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long edgeId) {
        graph.deleteEdge(auth, edgeId);
        return ApiResponse.success();
    }

    @GetMapping("/courses")
    public ApiResponse<List<Map<String, Object>>> getTeacherCourses(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        Long teacherId = access.teacherId(authorization);
        List<TeachingClass> classes = teachingClassRepository.findByTeacherIdAndDeletedFalse(teacherId);

        Set<String> seenCourses = new HashSet<>();
        List<Map<String, Object>> courses = new ArrayList<>();

        for (TeachingClass tc : classes) {
            if ("IMPORTED".equals(tc.getClassType())) continue;
            String courseName = TeachingClassRepository.courseNameOf(tc);

            if (!seenCourses.contains(courseName)) {
                seenCourses.add(courseName);
                Map<String, Object> course = new LinkedHashMap<>();
                course.put("id", tc.getId());
                course.put("courseName", courseName);
                course.put("className", tc.getClassName());
                course.put("semester", tc.getSemester());
                courses.add(course);
            }
        }

        return ApiResponse.success(courses);
    }
}
