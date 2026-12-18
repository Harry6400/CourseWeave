package com.smartcourse.backend.assessment.lookup;

import com.smartcourse.backend.entity.VideoLearningLog;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface VideoLearningLogLookup extends Repository<VideoLearningLog, Long> {
    List<VideoLearningLog> findByResourceIdOrVideoId(Long resourceId, Long videoId);
}
