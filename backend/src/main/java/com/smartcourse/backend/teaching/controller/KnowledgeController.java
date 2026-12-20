package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.dto.TeachingRequests.*;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.knowledge.GraphQueries;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {
    private final GraphCommands commands;
    private final GraphQueries queries;

    public KnowledgeController(GraphCommands commands, GraphQueries queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/courses")
    public ApiResponse<List<Map<String, Object>>> getTeacherCourses(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return ApiResponse.success(queries.courses(auth));
    }

    @GetMapping("/graph")
    public ApiResponse<Map<String, Object>> graph(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId) {
        return ApiResponse.success(queries.graph(auth, courseId));
    }

    @GetMapping("/v1/graph-version")
    public ApiResponse<GraphQueries.GraphVersion> graphVersion(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @Parameter(required = true) @RequestParam(required = false) Long courseId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().cachePrivate().getHeaderValue());
        return ApiResponse.success(queries.graphVersion(auth, courseId));
    }

    @PostMapping("/nodes")
    public ApiResponse<KnowledgeNode> createNode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody CreateKnowledgeNodeRequest request,
            @RequestParam(required = false) Long expectedVersion) {
        return ApiResponse.success(commands.createNode(auth, request, expectedVersion));
    }

    @PutMapping("/nodes/{nodeId}")
    public ApiResponse<KnowledgeNode> updateNode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long nodeId,
            @RequestBody UpdateKnowledgeNodeRequest request,
            @RequestParam(required = false) Long expectedVersion) {
        return ApiResponse.success(commands.updateNode(auth, nodeId, request, expectedVersion));
    }

    @DeleteMapping("/nodes/{nodeId}")
    public ApiResponse<Void> deleteNode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long nodeId,
            @RequestParam(required = false) Long expectedVersion) {
        commands.deleteNode(auth, nodeId, expectedVersion);
        return ApiResponse.success();
    }

    @PostMapping("/edges")
    public ApiResponse<KnowledgeEdge> createEdge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody CreateKnowledgeEdgeRequest request,
            @RequestParam(required = false) Long expectedVersion,
            @RequestParam(required = false) Boolean syncHierarchy) {
        return ApiResponse.success(commands.createEdge(auth, request, expectedVersion,
                syncHierarchy != null ? syncHierarchy : expectedVersion == null));
    }

    @PutMapping("/edges/{edgeId}")
    public ApiResponse<KnowledgeEdge> updateEdge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long edgeId,
            @RequestBody UpdateKnowledgeEdgeRequest request,
            @RequestParam(required = false) Long expectedVersion,
            @RequestParam(required = false) Boolean syncHierarchy) {
        return ApiResponse.success(commands.updateEdge(auth, edgeId, request, expectedVersion,
                syncHierarchy != null ? syncHierarchy : expectedVersion == null));
    }

    @DeleteMapping("/edges/{edgeId}")
    public ApiResponse<Void> deleteEdge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long edgeId,
            @RequestParam(required = false) Long expectedVersion,
            @RequestParam(required = false) Boolean syncHierarchy) {
        commands.deleteEdge(auth, edgeId, expectedVersion, syncHierarchy != null ? syncHierarchy : expectedVersion == null);
        return ApiResponse.success();
    }
}
