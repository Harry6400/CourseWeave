package com.smartcourse.backend.teaching.dto;

import com.smartcourse.backend.common.BusinessException;
import java.util.HashSet;
import java.util.List;

/** Only selections and an instructional goal are accepted. Excerpts always come from the database. */
public final class GroundingRequests {
    private GroundingRequests() {}

    public record Query(Long graphVersion, List<Long> knowledgeNodeIds, String goal) {
        public void validate() {
            if (graphVersion == null || graphVersion < 0 || goal == null || goal.length() > 16000)
                throw new BusinessException(400, "请核对图谱版本和教学目标，目标最多 16000 字");
            if (knowledgeNodeIds == null || knowledgeNodeIds.isEmpty() || knowledgeNodeIds.size() > 100
                    || knowledgeNodeIds.stream().anyMatch(id -> id == null || id < 1)
                    || new HashSet<>(knowledgeNodeIds).size() != knowledgeNodeIds.size())
                throw new BusinessException(400, "请选择 1 到 100 个不同的知识点");
        }
    }

    public record Generate(Long graphVersion, List<Long> knowledgeNodeIds, String goal, List<String> keys) {
        public Query query() {
            var request = new Query(graphVersion, knowledgeNodeIds, goal);
            request.validate();
            if (goal.isBlank()) throw new BusinessException(400, "请先填写教学目标");
            if (keys == null || keys.isEmpty() || keys.size() > 4 || new HashSet<>(keys).size() != keys.size()
                    || keys.stream().anyMatch(k -> k == null || !k.matches("[0-9a-f]{64}")))
                throw new BusinessException(400, "请选择 1 到 4 条不同的资料引文");
            return request;
        }
    }
}
