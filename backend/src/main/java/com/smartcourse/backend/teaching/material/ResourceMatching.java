package com.smartcourse.backend.teaching.material;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.teaching.entity.AiResult;
import com.smartcourse.backend.teaching.repository.AiResultRepository;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.service.MaterialEvidence;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ResourceMatching {
    static final String TYPE = "TEACHING_LOCAL_V1", TARGET = "MATERIAL_EDITION", STATUS = "CANDIDATE";
    private static final int MAX = 20 * 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Path root;
    private final EditionFiles originals;
    private final TeacherCourseAccess access;
    private final EditionService service;
    private final MaterialEditionRepository editions;
    private final CourseResourceRepository resources;
    private final AiResultRepository results;
    private final TransactionTemplate tx;
    private final EntityManager em;

    public ResourceMatching(@Value("${file.upload-dir:uploads}") String dir, TeacherCourseAccess access,
            EditionService service, MaterialEditionRepository editions, CourseResourceRepository resources,
            AiResultRepository results, TransactionTemplate tx, EntityManager em, EditionFiles originals) {
        this.originals = originals;
        this.root = Path.of(dir).toAbsolutePath().normalize();
        this.access = access;
        this.service = service;
        this.editions = editions;
        this.resources = resources;
        this.results = results;
        this.tx = tx;
        this.em = em;
    }

    private static BusinessException missing() {
        return new BusinessException(404, "找不到本人的当前版本资料或候选结果");
    }

    private CourseResource current(String auth, Long expected, Long id) {
        Long teacher = access.teacherId(auth);
        if (id == null) throw missing();
        var r = resources.findById(id).orElseThrow(ResourceMatching::missing);
        if (!teacher.equals(r.getUploaderId()) || r.getClassId() == null ||
                (expected != null && !expected.equals(r.getClassId()))) throw missing();
        service.requireCurrent(auth, r.getClassId(), id);
        // Legacy resources accept caller-supplied URLs. Only edition uploads have server-owned paths.
        if (!editions.existsById(id)) throw missing();
        return r;
    }

    private List<MaterialEvidence.Fragment> document(CourseResource r) {
        String url = r.getFileUrl();
        boolean managed = EditionFiles.managed(r);
        if (url == null || !managed && !url.matches("/uploads/[0-9]{4}/[0-9]{2}/[a-f0-9]{32}([.][a-zA-Z0-9]{1,16})?"))
            throw missing();
        String name = managed ? r.getFileName() : url;
        if (name == null || !name.toLowerCase(Locale.ROOT).matches(".*[.](pptx|docx|pdf|md|txt|py|csv|ipynb)"))
            return List.of();
        try {
            var path = managed ? originals.resolve(r) : root.toRealPath().resolve(url.substring("/uploads/".length()));
            if (!path.toRealPath().equals(path) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                throw missing();
            try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                byte[] content = input.readNBytes(MAX + 1);
                if (content.length > MAX) throw new BusinessException(413, "自动分析仅支持 20 MB 以内文档");
                if (!Objects.equals((long) content.length, r.getFileSize())) throw missing();
                var parts = MaterialEvidence.parse(name, content);
                if (parts.isEmpty()) throw new BusinessException(422, "未提取到正文");
                return parts;
            }
        } catch (IOException ex) {
            throw new BusinessException(422, "无法读取本机原件，请上传新版本");
        }
    }

    public AiResult extract(String auth, Long expected, Long id, Long version) {
        var r = current(auth, expected, id);
        Long course = r.getClassId();
        var parts = document(r);
        return tx.execute(status -> {
            access.lockCourse(auth, course).requireOpen();
            // Recheck after parsing, including when the web request shares a persistence context.
            if (em.contains(r)) em.refresh(r);
            current(auth, course, id);
            var hits = service.rematch(course, id, version, parts);
            var summary = new Summary(parts.isEmpty() ? "SAVED" : "LOCAL",
                    hits.stream().map(h -> new Candidate(h.nodeId(), h.number(), h.second())).toList());
            var result = results.findFirstByClassIdAndTargetTypeAndTargetIdAndResultTypeAndStudentIdIsNullAndStatusOrderByIdDesc(
                    course, TARGET, id, TYPE, STATUS).orElseGet(AiResult::new);
            String json;
            try { json = JSON.writeValueAsString(summary); }
            catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
            if (json.equals(result.getResultJson())) return result;
            result.setClassId(course);
            result.setResultType(TYPE);
            result.setTargetType(TARGET);
            result.setTargetId(id);
            result.setStatus(STATUS);
            result.setUpdatedAt(LocalDateTime.now());
            if (result.getId() == null) result.setCreatedAt(result.getUpdatedAt());
            result.setResultJson(json);
            return results.save(result);
        });
    }

    record Candidate(Long nodeId, int number, Integer second) {}
    record Summary(String source, List<Candidate> candidates) {}

    public AiResult get(String auth, Long expected, Long id) {
        access.teacherId(auth);
        var result = results.findById(id).filter(r -> TYPE.equals(r.getResultType()) &&
                TARGET.equals(r.getTargetType()) && STATUS.equals(r.getStatus()) && r.getStudentId() == null &&
                r.getClassId() != null && (expected == null || expected.equals(r.getClassId())))
                .orElseThrow(ResourceMatching::missing);
        current(auth, result.getClassId(), result.getTargetId());
        return result;
    }
}
