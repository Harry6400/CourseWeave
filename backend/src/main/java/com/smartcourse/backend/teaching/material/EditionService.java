package com.smartcourse.backend.teaching.material;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.teaching.dto.EditionRequests.Upload;
import com.smartcourse.backend.teaching.dto.EditionRequests.ReadCitation;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import org.springframework.web.multipart.MultipartFile;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.MaterialEvidence;
import com.smartcourse.backend.teaching.service.MaterialEvidence.*;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EditionService {
    public static final String DRAFT = "DRAFT";

    public record Detail(Long id, Long previousId, int revision, String fileName, String fileUrl,
                         String audience, List<Hit> hits, List<Hit> confirmed, String purpose, List<Change> changes, Long version) {
        public boolean isDraft() { return DRAFT.equals(audience); }
    }
    @Schema(name = "EditionSummary")
    public record Summary(Long id, String audience, int revision, Long previousId, Long version) {
        public boolean isDraft() { return DRAFT.equals(audience); }
    }
    public record Citation(Long courseId, Long classId, Long graphVersion, Long id, int revision, Long version,
                           String fileName, String fileUrl, List<Hit> confirmed) {}
    private static final ObjectMapper JSON = new ObjectMapper();
    private final TeacherCourseAccess access;
    private final MaterialEditionRepository editions;
    private final CourseResourceRepository resources;
    private final KnowledgeNodeRepository nodes;
    private final GraphRevisions revisions;

    public EditionService(TeacherCourseAccess access, MaterialEditionRepository editions,
                          CourseResourceRepository resources, KnowledgeNodeRepository nodes, GraphRevisions revisions) {
        this.access = access;
        this.editions = editions;
        this.resources = resources;
        this.nodes = nodes;
        this.revisions = revisions;
    }

    private static String encode(Object value) {
        try { return JSON.writeValueAsString(value); }
        catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }
    private static <T> List<T> decode(String value, Class<T[]> type) {
        if (value == null || value.equals("null")) return List.of();
        try { return Arrays.asList(JSON.readValue(value, type)); }
        catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }

    public void requireNodes(Long courseId, List<Long> selected) {
        if (selected == null || selected.isEmpty()) return;
        if (selected.stream().anyMatch(Objects::isNull) || selected.size() > 100 ||
                nodes.findByCourseIdAndIdInAndDeletedFalseAndStatusOrderById(courseId, selected, "CONFIRMED").size()
                        != new HashSet<>(selected).size())
            throw new BusinessException(422, "资料只能关联本课已确认的知识点");
    }

    public String audience(TeacherCourseAccess.Course course, List<Long> selected) {
        course.requireOpen();
        if (selected == null) return "*";
        if (selected.isEmpty()) throw new BusinessException(400, "请指定可见班级");
        var ids = course.members().stream().filter(c -> "OPEN".equals(c.getStatus())).map(c -> c.getId()).toList();
        if (!ids.containsAll(selected)) throw new BusinessException(403, "可见班级与课程不符或已归档");
        return "," + String.join(",", selected.stream().distinct().sorted().map(String::valueOf).toList()) + ",";
    }

    /** Older clients do not send a publication decision. Never silently widen existing access. */
    public String publication(TeacherCourseAccess.Course course, List<Long> selected, Boolean draft, Detail previous) {
        course.requireOpen();
        if (Boolean.TRUE.equals(draft) || draft == null && previous != null && previous.isDraft()) return DRAFT;
        if (draft == null && selected == null && previous != null && previous.audience() != null)
            return previous.audience();
        return audience(course, selected);
    }

    public List<Summary> list(String auth, Long courseId) {
        access.requireTeacher(auth, courseId);
        return editions.findByCourseId(courseId).stream()
                .map(e -> new Summary(e.getId(), e.getAudience(), e.getRevision(), e.getPreviousId(), e.getLockVersion())).toList();
    }

    private CourseResource resource(Long courseId, Long id) {
        return resources.findById(id).filter(r -> courseId.equals(r.getClassId()))
                .orElseThrow(() -> new BusinessException(404, "找不到此课程的资料"));
    }

    public void requireCurrent(String auth, Long courseId, Long id) {
        access.requireTeacher(auth,courseId);
        currentResource(courseId, id);
    }

    private CourseResource currentResource(Long courseId, Long id) {
        var file = resource(courseId, id);
        if (file.getDeleted() || editions.existsByPreviousId(id))
            throw new BusinessException(409,"旧版已更新，请刷新");
        return file;
    }

    /** Teacher history can contain retired files. A classroom citation must be current in a single snapshot. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Citation citation(String auth, Long id, ReadCitation request) {
        Long courseId = request.courseId(), room = request.classId(), node = request.nodeId();
        if (courseId == null || room == null || node == null || request.revision() == null || request.version() == null)
            throw new BusinessException(400, "请指定课程、教学班、知识点和资料版本");
        var course = access.course(access.teacherId(auth), courseId);
        if (course.members().stream().noneMatch(c -> room.equals(c.getId()) && "OPEN".equals(c.getStatus())))
            throw new BusinessException(403, "教学班不可用，请重新选择");
        revisions.check(courseId, request.graphVersion());
        var file = currentResource(courseId, id);
        var item = editions.findById(id).filter(e -> courseId.equals(e.courseId))
                .orElseThrow(() -> new BusinessException(404, "未找到本课的资料版本"));
        if (!MaterialAccess.visible(item.audience, Set.of(room)))
            throw new BusinessException(403, "该版资料对指定教学班不可见");
        if (item.revision != request.revision() || !request.version().equals(item.lockVersion))
            throw new BusinessException(409, "资料或确认引文已更新，请刷新后重新核对");
        requireNodes(courseId, List.of(node));
        var confirmed = decode(item.confirmed, Hit[].class).stream()
                .filter(h -> node.equals(h.nodeId()) && h.quote() != null && !h.quote().isBlank()).toList();
        if (confirmed.isEmpty()) throw new BusinessException(409, "该知识点的引文已撤销或发生变化，请重新核对");
        return new Citation(courseId, room, request.graphVersion(), id, item.revision, item.lockVersion,
                file.getFileName(), file.getFileUrl(), confirmed);
    }

    public Detail detail(String auth, Long courseId, Long id) {
        access.requireTeacher(auth, courseId);
        var r = resource(courseId, id);
        var e = editions.findById(id).orElseGet(MaterialEdition::new);
        return new Detail(id, e.previousId, Math.max(1,e.revision), r.getFileName(), r.getFileUrl(), e.audience,
                decode(e.evidence, Hit[].class), decode(e.confirmed, Hit[].class), e.purpose,
                decode(e.changes, Change[].class), e.lockVersion);
    }

    public record Attachment(Long id, String title, String fileName, String type, int revision, String purpose,
                             List<Hit> evidence, Long version) {}

    /** Bulk reads inside the course write transaction. Preserve the teacher's selection order. */
    public List<Attachment> attachments(String auth, Long courseId, Long classId, Set<Long> selected) {
        if (selected.isEmpty()) return List.of();
        var course = access.visibleCourse(auth, courseId);
        if (course.members().stream().noneMatch(room -> room.getId().equals(classId))) {
            throw new BusinessException(403, "请选择本课程的教学班");
        }
        Long teacher = course.anchor().getTeacherId();
        var metadata = new HashMap<Long,MaterialEditionRepository.AttachmentRow>();
        editions.currentAttachments(selected, courseId, teacher, classId).forEach(row -> metadata.put(row.getId(), row));
        List<Attachment> out = new ArrayList<>();
        for (Long id : selected) {
            var row = metadata.get(id);
            if (row == null)
                throw new BusinessException(409, "资料 #" + id + " 不属于本课或已有新版，请核对附件和追问出处");
            boolean legacy = row.getRevision() == null;
            if (legacy ? !classId.equals(row.getClassId()) : !MaterialAccess.visible(row.getAudience(), Set.of(classId)))
                throw new BusinessException(403,"资料 #" + id + " 未对当前班开放，请核对附件和追问出处");
            out.add(new Attachment(id, row.getTitle(), row.getFileName(), row.getFileType(),
                    legacy ? 1 : Math.max(1, row.getRevision()), row.getPurpose(),
                    decode(row.getConfirmed(), Hit[].class), row.getLockVersion()));
        }
        return out;
    }

    public Detail store(String auth, Long teacher, Upload input, MultipartFile file, String diskKey, List<Fragment> parts) {
        Long courseId = input.courseId(), previous = input.previousId();
        var course = access.lockCourse(auth, courseId);
        course.requireChapter(input.catalogNodeId());
        requireNodes(courseId, input.knowledgeNodeIds());
        Detail prior = null;
        if (previous != null) {
            requireCurrent(auth, courseId, previous);
            prior = detail(auth, courseId, previous);
            if (input.previousVersion() != null && !Objects.equals(input.previousVersion(), prior.version()))
                throw new BusinessException(409, "旧版已被编辑，请重新核对范围和引文");
        } else if (input.previousVersion() != null) {
            throw new BusinessException(400, "缺少上一版资料编号");
        }
        String scope = publication(course, input.audience(), input.draft(), prior);
        CourseResource r = new CourseResource();
        r.setUploaderId(teacher);
        r.setClassId(courseId);
        r.setResourceType(input.resourceType());
        r.setResourceTitle(input.resourceTitle().strip());
        r.setCatalogNodeId(input.catalogNodeId());
        r.setFileName(EditionFiles.fileName(file));
        r.setFileSize(file.getSize());
        String type = file.getContentType();
        r.setMimeType(type != null && type.length() <= 128 ? type : "application/octet-stream");
        r.setDurationSeconds(input.durationSeconds());
        r.setKnowledgeNodeIdsJson(encode(input.knowledgeNodeIds() == null ? List.of() : input.knowledgeNodeIds()));
        r.setPreviewStatus("READY");
        r.setDownloadEnabled(input.downloadEnabled());
        r.setSortOrder(0);
        resources.save(r);
        r.setFileUrl(EditionFiles.url(r.getId()));
        return add(auth, courseId, r, prior, parts, scope, diskKey);
    }

    /** Attach metadata to an original already owned by this course. No public HTTP route accepts a disk key. */
    @Transactional
    public Detail register(String auth, Long courseId, CourseResource file, Long previous, List<Fragment> parts, String scope) {
        access.lockCourse(auth, courseId).requireOpen();
        var saved = resource(courseId, file.getId());
        if (saved.getDeleted() || editions.existsById(saved.getId()))
            throw new BusinessException(409, "资料已更新，请刷新");
        if (previous != null) requireCurrent(auth, courseId, previous);
        return add(auth, courseId, saved, previous == null ? null : detail(auth, courseId, previous), parts, scope, null);
    }

    private Detail add(String auth, Long courseId, CourseResource r, Detail prior, List<Fragment> parts,
                       String scope, String diskKey) {
        var e = new MaterialEdition();
        e.id = r.getId();
        e.originalKey = diskKey;
        e.courseId = courseId;
        e.audience = scope;
        e.revision = 1;
        if (prior != null) {
            var old = resource(courseId, prior.id());
            e.changes = encode(prior.confirmed().stream().map(h -> MaterialEvidence.compare(h, parts)).toList());
            e.previousId = prior.id();
            e.revision = prior.revision() + 1;
            old.setDeleted(true);
        }
        e.evidence = encode(MaterialEvidence.match(parts, nodes.findByCourseIdAndDeletedFalse(courseId)));
        editions.saveAndFlush(e);
        return detail(auth, courseId, r.getId());
    }

    List<Hit> rematch(Long courseId, Long id, Long expected, List<Fragment> parts) {
        var e = editions.findById(id).filter(item -> courseId.equals(item.courseId))
                .orElseThrow(() -> new BusinessException(404, "请通过资料版本上传原件"));
        if (expected != null && !expected.equals(e.lockVersion))
            throw new BusinessException(409, "资料已变更，请重新打开");
        var before = decode(e.evidence, Hit[].class);
        if (parts.isEmpty()) {
            if (before.isEmpty()) throw new BusinessException(422, "没有可复用的字幕命中，请附字幕上传新版");
            return before;
        }
        var graph = nodes.findByCourseIdAndDeletedFalse(courseId);
        graph.sort(Comparator.comparing(n -> n.getId()));
        var hits = MaterialEvidence.match(parts, graph);
        if (!hits.equals(before)) {
            e.evidence = encode(hits);
            editions.flush();
        }
        return hits;
    }

    @Transactional
    public Detail confirm(String auth, Long courseId, Long id, Long version, List<Integer> positions, String purpose) {
        access.lockCourse(auth, courseId).requireOpen();
        var r = resource(courseId, id);
        var e = editions.findById(id).orElseThrow(() -> new BusinessException(404, "当前资源尚未分析"));
        if (!Objects.equals(e.lockVersion, version) || r.getDeleted()) throw new BusinessException(409, "资料已更新，请重新核对");
        if (positions == null || purpose == null || purpose.isBlank() || purpose.length() > 100) {
            throw new BusinessException(400, "请指定引用内容和用途");
        }
        var hits = decode(e.evidence, Hit[].class);
        var selected = new ArrayList<Hit>();
        for (var pos : new LinkedHashSet<>(positions)) {
            if (pos == null || pos < 0 || pos >= hits.size()) throw new BusinessException(400, "无效的片段编号");
            selected.add(hits.get(pos));
        }
        var ids = new LinkedHashSet<>(decode(r.getKnowledgeNodeIdsJson(), Long[].class));
        decode(e.confirmed, Hit[].class).forEach(h -> ids.remove(h.nodeId()));
        var confirmedIds = selected.stream().map(Hit::nodeId).distinct().toList();
        if (!confirmedIds.isEmpty() && nodes.findByCourseIdAndIdInAndDeletedFalseAndStatusOrderById(courseId, confirmedIds, "CONFIRMED").size() != confirmedIds.size())
            throw new BusinessException(409, "知识点已失效");
        ids.addAll(confirmedIds);
        r.setKnowledgeNodeIdsJson(encode(ids));
        e.confirmed = encode(selected);
        e.purpose = purpose;
        editions.flush();
        return detail(auth, courseId, id);
    }

    public void changeScope(Long id, String scope, Long expected, List<Long> nodeIds) {
        var edition = editions.findById(id).orElseThrow(() -> new BusinessException(404, "请先上传新版本"));
        if (!Objects.equals(expected, edition.lockVersion)) throw new BusinessException(409, "资料已更新，请刷新");
        if (nodeIds != null) {
            var kept = decode(edition.confirmed, Hit[].class).stream().filter(h -> nodeIds.contains(h.nodeId())).toList();
            edition.confirmed = encode(kept);
        }
        edition.audience = scope;
        edition.metadataChanges++;
    }
}
