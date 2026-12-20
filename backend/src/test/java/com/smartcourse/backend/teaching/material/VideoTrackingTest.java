package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.entity.VideoLearningLog;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class VideoTrackingTest {
    private VideoLearningLog event(long student,String action,int start,int end) {
        var event = new VideoLearningLog();
        event.setStudentId(student);
        event.setActionType(action);
        event.setPlayStartSecond(start);
        event.setPlayEndSecond(end);
        event.setWatchedSeconds(end-start);
        return event;
    }

    @Test
    void seekingIsNotWatchTimeAndReplaysCannotInflateCompletion() {
        var file = new CourseResource();
        file.setId(2L);
        file.setDurationSeconds(30);
        var result=VideoTracking.summarize(file,List.of(event(1,"PLAY",0,30),event(1,"REPLAY",0,10),
                event(2,"PLAY",0,10),event(2,"SEEK",10,30)));
        assertThat(result).containsEntry("learnerCount",2).containsEntry("totalWatchedSeconds",50L)
                .containsEntry("averageCompletionRate",67);
        assertThat((List<?>)result.get("heatmap")).hasSize(3);
        assertThat((List<?>)result.get("skippedSegments")).isNotEmpty();
        assertThat((List<?>)result.get("repeatedSegments")).isNotEmpty();
    }
}
