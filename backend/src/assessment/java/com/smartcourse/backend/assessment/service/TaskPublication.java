package com.smartcourse.backend.assessment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.assessment.entity.LearningTask;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.TaskKnowledge;
import com.smartcourse.backend.controller.RequestMaps;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskPublication {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> EDITABLE_STATES = Set.of("DRAFT", "PUBLISHED", "CLOSED");
    private final TaskKnowledge knowledge;

    public TaskPublication(TaskKnowledge knowledge) {
        this.knowledge = knowledge;
    }

    /** For a status-only edit, recheck the stored selection, never just the supplied fields. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(String auth, LearningTask task, String status, Long courseId,
                      Long graphVersion, List<Long> ids) {
        if (status != null && !EDITABLE_STATES.contains(status)) {
            throw new BusinessException(400, "任务状态无效，成绩状态由批改流程维护");
        }
        String target = status == null ? task.getStatus() : status;
        if (target == null) throw new BusinessException(400, "请选择保存草稿或发布任务");
        if (task.getId() == null && ids == null) ids = List.of();
        if (ids == null) {
            if ((courseId != null && !Objects.equals(courseId, task.getCourseId())) ||
                    (graphVersion != null && !Objects.equals(graphVersion, task.getGraphVersion()))) {
                throw new BusinessException(400, "切换图谱版本时请重新提交选中的知识点");
            }
            courseId = task.getCourseId();
            graphVersion = task.getGraphVersion();
        }
        if (!"DRAFT".equals(target) && !"CLOSED".equals(target)) {
            if (ids == null) ids = storedIds(task.getKnowledgeNodeIdsJson());
            if (ids.isEmpty()) throw new BusinessException(400, "发布任务至少需要关联一个知识点");
            if (courseId == null || graphVersion == null) {
                throw new BusinessException(400, "请从当前课程图谱重新选择知识点并提交图谱版本");
            }
            var selection = knowledge.confirmForTask(auth, courseId, task.getClassId(), graphVersion, ids);
            task.setReferenceId(selection.referenceId());
            ids = selection.nodeIds();
        } else if (ids != null) {
            task.setReferenceId(null);
        }
        if (ids != null) {
            task.setCourseId(courseId);
            task.setGraphVersion(graphVersion);
            task.setKnowledgeNodeIdsJson(RequestMaps.json(ids));
        }
        task.setStatus(target);
    }

    private List<Long> storedIds(String value) {
        if (value == null || value.isBlank()) return List.of();
        try {
            var array = JSON.readTree(value);
            if (array.isArray()) {
                List<Long> ids = new ArrayList<>();
                for (var node : array) {
                    if (!node.isIntegralNumber() || !node.canConvertToLong()) {
                        throw new BusinessException(400, "原任务知识点编号无效，请重新选择");
                    }
                    ids.add(node.longValue());
                }
                return ids;
            }
        } catch (JsonProcessingException ignored) {
            // Legacy rows can contain invalid JSON. Do not infer or replace a selection.
        }
        throw new BusinessException(400, "原任务知识点记录异常，请重新选择");
    }
}
