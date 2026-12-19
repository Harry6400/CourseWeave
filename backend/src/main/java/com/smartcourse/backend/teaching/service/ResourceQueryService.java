package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.PageResult;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import jakarta.persistence.criteria.Predicate;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
public class ResourceQueryService {
    private final CourseResourceRepository files;
    private final TeachingClassRepository classes;
    public ResourceQueryService(CourseResourceRepository files, TeachingClassRepository classes) {
        this.files = files;
        this.classes = classes;
    }

    public PageResult<CourseResource> page(Long userId, Set<Long> allowed, Long courseId, Long classId,
                                            Long catalogNodeId, String type, String keyword, int page, int size) {
        if (page < 1 || size < 1 || size > 1000 || (long)(page - 1) * size > Integer.MAX_VALUE)
            throw new BusinessException(400, "页码或每页条数无效");
        var scoped = new HashSet<>(allowed);
        if (courseId != null) {
            var root = classes.findById(courseId).filter(c -> !c.getDeleted() && userId.equals(c.getTeacherId()))
                    .orElseThrow(() -> new BusinessException(403, "无权查看该课程"));
            if ("IMPORTED".equals(root.getClassType()) || !courseId.equals(classes.courseIdOf(root)))
                throw new BusinessException(400, "请使用课程 ID");
            var name = TeachingClassRepository.courseNameOf(root);
            scoped.retainAll(classes.findByTeacherIdAndDeletedFalse(userId).stream()
                    .filter(c -> name.equals(TeachingClassRepository.courseNameOf(c)))
                    .map(TeachingClass::getId).collect(Collectors.toSet()));
        }
        if (classId != null) scoped.retainAll(Set.of(classId));
        var result = files.findAll((root, query, cb) -> {
            List<Predicate> filters = new ArrayList<>();
            var visible = scoped.isEmpty() ? cb.disjunction() : root.get("classId").in(scoped);
            if (classId == null && courseId == null)
                visible = cb.or(visible, cb.and(cb.isNull(root.get("classId")), cb.equal(root.get("uploaderId"), userId)));
            filters.add(visible);
            filters.add(cb.isFalse(root.get("deleted")));
            if (catalogNodeId != null) filters.add(cb.equal(root.get("catalogNodeId"), catalogNodeId));
            if (type != null && !type.isBlank())
                filters.add(Set.of("WORD", "DOC").contains(type) ? root.get("resourceType").in("WORD", "DOC") : cb.equal(root.get("resourceType"), type));
            if (keyword != null && !keyword.isBlank()) {
                var term = keyword.strip().toLowerCase(Locale.ROOT);
                filters.add(cb.or(cb.gt(cb.locate(cb.lower(root.get("resourceTitle")), term), 0),
                        cb.gt(cb.locate(cb.lower(root.get("fileName")), term), 0)));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        }, PageRequest.of(page - 1, size, Sort.by("id").descending()));
        return new PageResult<>(result.getContent(), page, size, result.getTotalElements());
    }
}
