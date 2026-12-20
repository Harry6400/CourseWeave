package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.service.MaterialEvidence.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class MaterialEvidenceTest {
    @Test
    void twoCaptionsWithDifferentClockFormats() {
        var srt=MaterialEvidence.captions("1\r\n00:01:17,050 --> 00:01:22,050\r\n比较时间和线路\r\n\r\n2\r\n01:00:00,000 --> 01:00:03,000\r\n多键连接");
        assertThat(srt).extracting(Fragment::second).containsExactly(77,3600);
        assertThat(srt.get(0).text()).isEqualTo("比较时间和线路");
        var vtt=MaterialEvidence.captions("WEBVTT\n\n00:12.000 --> 00:17.030\n命中内容\n");
        assertThat(vtt).singleElement().satisfies(f->assertThat(f.second()).isEqualTo(12));
        assertThatThrownBy(()->MaterialEvidence.captions("no cues")).isInstanceOf(BusinessException.class);
    }

    @Test
    void repeatedOrChangedQuotesNeverMoveAutomatically() {
        var hit=new Hit(1L,"内连接","合并",1,"第1页",null,"合并","按两列合并");
        var moved=new Fragment(2,"第2页",null,"按两列合并");
        assertThat(MaterialEvidence.compare(hit,List.of(moved)).state()).isEqualTo("位置变化");
        assertThat(MaterialEvidence.compare(hit,List.of(moved,moved)).state()).isEqualTo("多处匹配");
        assertThat(MaterialEvidence.compare(hit,List.of(new Fragment(1,"第1页",null,"按一列合并"))).state()).isEqualTo("上下文变化");
        assertThat(MaterialEvidence.compare(hit,List.of()).state()).isEqualTo("未找到原文");
    }

    @Test
    void stablePythonKeyIsTeacherScopedAndWhitespaceTolerant() {
        assertThat(PythonCourse.require(" PYTHON 编程与数据分析基础 ")).isEqualTo(PythonCourse.TITLE);
        assertThat(PythonCourse.key(4L)).isEqualTo(PythonCourse.key(4L)).isNotEqualTo(PythonCourse.key(5L));
        assertThatThrownBy(()->PythonCourse.require("Java")).isInstanceOf(BusinessException.class);
    }
}
