package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.knowledge.NodeUsageQuery;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
public class NodeUsageController {
    private final NodeUsageQuery usage;

    public NodeUsageController(NodeUsageQuery usage) {
        this.usage = usage;
    }

    @GetMapping("/api/knowledge/v1/nodes/{nodeId}/usage")
    public ApiResponse<NodeUsageQuery.Usage> get(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId, @PathVariable Long nodeId, @RequestParam Long graphVersion,
            @RequestParam(name = "classId", required = false) List<Long> rooms) {
        // A blank or repeated scope must not become an unscoped editor query.
        if (rooms != null && (rooms.size() != 1 || rooms.get(0) == null || rooms.get(0) < 1))
            throw new BusinessException(400, "请指定唯一有效的教学班");
        return ApiResponse.success(usage.read(auth, courseId, nodeId, graphVersion, rooms == null ? null : rooms.get(0)));
    }
}
