package com.smartcourse.backend.assessment.repository;

import com.smartcourse.backend.assessment.entity.LearningTask;
import com.smartcourse.backend.common.BusinessException;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface LearningTaskRepository extends JpaRepository<LearningTask, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from LearningTask t where t.id = ?1 and t.deleted = false")
    Optional<LearningTask> lockTask(Long id);

    default LearningTask lockForReview(Long id) {
        var task = lockTask(id).orElseThrow(() -> new BusinessException(4001, "任务不存在"));
        if (!"PUBLISHED".equals(task.getStatus()) && !"READY_TO_PUBLISH".equals(task.getStatus())) {
            throw new BusinessException(409, "当前任务状态不允许提交或批改，请刷新核对");
        }
        return task;
    }

    List<LearningTask> findByClassIdAndDeletedFalse(Long classId);

    List<LearningTask> findByClassIdInAndDeletedFalse(List<Long> classIds);

    List<LearningTask> findByPaperIdAndDeletedFalse(Long paperId);
}
