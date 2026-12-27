package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class MaterialAccess {
    private final MaterialEditionRepository editions;
    private final TeachingClassRepository classes;
    public MaterialAccess(MaterialEditionRepository editions, TeachingClassRepository classes) {
        this.editions = editions;
        this.classes = classes;
    }

    public boolean versioned(Long id) { return editions.existsById(id); }

    public void deleted(Long id) {
        editions.findById(id).ifPresent(e -> e.retired = false);
    }

    public static boolean visible(String audience, Set<Long> ids) {
        if (audience == null || ids.isEmpty() || EditionService.DRAFT.equals(audience)) return false;
        if (EditionSeries.future(audience)) return ids.stream().anyMatch(id -> !audience.contains("," + id + ","));
        return audience.startsWith(",") && ids.stream().anyMatch(id -> audience.contains("," + id + ","));
    }

    /** Overrides for teaching editions only. Existing task attachments keep their own class scope. */
    public Map<Long, Boolean> overrides(Set<Long> memberships) {
        var allowed = new HashMap<Long, Boolean>();
        if (memberships.isEmpty()) return allowed;
        var teachers = new HashSet<Long>();
        for (var c : classes.findAllById(memberships)) if (!c.getDeleted()) teachers.add(c.getTeacherId());
        for (var teacher : teachers) {
            var groups = TeacherCourseAccess.group(classes.findByTeacherIdAndDeletedFalse(teacher));
            for (var group : groups) {
                Set<Long> active = new HashSet<>();
                for (var c : group.members()) if ("OPEN".equals(c.getStatus()) && memberships.contains(c.getId())) active.add(c.getId());
                for (var ed : editions.findByCourseId(group.id())) {
                    allowed.put(ed.getId(), !ed.getDeleted() && visible(ed.getAudience(), active));
                }
            }
        }
        return allowed;
    }
}
