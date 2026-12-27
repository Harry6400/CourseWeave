package com.smartcourse.backend.teaching.schedule;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.schedule.ScheduleService.Lesson;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.List;

/** One bounded, versioned timetable per teacher. All writers lock the owner first. */
@Entity
@Table(name = "teaching_agenda")
class TeacherAgenda {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Id
    @Column(name = "teacher_id")
    private Long teacherId;

    @Column(name = "revision", nullable = false)
    private long revision;

    @Column(name = "lessons_json", nullable = false, columnDefinition = "longtext")
    private String lessonsJson = "[]";

    protected TeacherAgenda() {}
    TeacherAgenda(Long teacherId) { this.teacherId = teacherId; }

    long version() { return revision; }

    List<Lesson> lessons() {
        try {
            List<Lesson> lessons = JSON.readValue(lessonsJson, new TypeReference<>() {});
            for (var row : lessons) row.validatedDate();
            return List.copyOf(lessons);
        } catch (JsonProcessingException | NullPointerException | BusinessException ex) {
            throw new BusinessException(409, "无法读取原日程，已保留原数据，请先检查存档");
        }
    }

    void replace(List<Lesson> lessons) {
        try {
            lessonsJson = JSON.writeValueAsString(lessons);
            revision++;
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("日程保存失败", ex);
        }
    }
}
