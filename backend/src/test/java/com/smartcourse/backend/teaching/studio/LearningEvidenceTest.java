package com.smartcourse.backend.teaching.studio;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.teaching.dto.StudioRequests.EvidenceQuery;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class LearningEvidenceTest {
    @Test
    void countsOneLatestObservationPerAliasAndNeverGuessesIndependence() throws Exception {
        var book = new ObjectMapper().readTree("""
            {"observations":[
              {"task":"A","topic":"合并","alias":"甲","id":"1","facts":"证据一","help":"AI 解释报错","levels":["需练习"]},
              {"task":"A","topic":"合并","alias":"乙","id":"2","facts":"证据二","help":"AI 提供代码","levels":["已展示"]},
              {"task":"A","topic":"合并","alias":"丙","id":"3","facts":"证据三","help":"独立作答"},
              {"task":"A","topic":"合并","alias":"丁","id":"4","facts":"证据四","help":"尚未说明"},
              {"task":"A","topic":"合并","alias":"甲","id":"5","facts":"旧观察","help":"独立作答","levels":["已展示"]},
              {"task":"B","topic":"合并","alias":"其他","facts":"其他任务"},
              {"task":"A","topic":"去重","alias":"其他","facts":"其他节点"}],
             "practice":{"retests":[
              {"source":"1","outcome":"独立通过","evidence":"证据","variant":"迁移题"},
              {"source":"2","outcome":"独立通过","evidence":" ","variant":"迁移题"},
              {"source":"3","outcome":"缺席"},
              {"source":"5","outcome":"未作答"}]}}
            """);
        var report = LearningEvidence.project(1L,2L,new EvidenceQuery(4L,"A",5L),7L,"合并",book);
        assertThat(report.observations()).isEqualTo(5);
        assertThat(report.dimensions().get(0)).isEqualTo(new LearningEvidence.Dimension("原理解释",1,1,2));
        assertThat(report.all()).isEqualTo(new LearningEvidence.FollowUp(4,1,0,1,0,1,1,0));
        assertThat(report.withAiHelp()).isEqualTo(new LearningEvidence.FollowUp(2,0,0,0,0,1,1,0));
    }
}
