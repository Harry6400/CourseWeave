package com.smartcourse.backend.assessment.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "assessment_grade_settings")
public class GradeSettings {
    @Id
    private Long classId;

    @Column(columnDefinition = "text", nullable = false)
    private String settingsJson;

    protected GradeSettings() {}

    public GradeSettings(Long classId, String settingsJson) {
        this.classId = classId;
        this.settingsJson = settingsJson;
    }

    public String getSettingsJson() { return settingsJson; }
}
