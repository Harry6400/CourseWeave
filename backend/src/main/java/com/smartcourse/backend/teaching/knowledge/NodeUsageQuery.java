package com.smartcourse.backend.teaching.knowledge;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.material.MaterialAccess;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;
import java.util.*;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Read a consistent graph and its teaching uses. Never return the notebook or a reference snapshot. */
@Service
public class NodeUsageQuery {
    public record Place(String location, Integer second, String quote, Integer fragmentNumber) {}
    public record Audience(Long id, String name) {}
    public record Material(Long id, String title, int revision, List<Audience> visibleTo,
                           List<Place> confirmed, boolean moreConfirmed) {}
    @Schema(name = "NodeUsageDesign")
    public record Design(Long classId, String className, String title, boolean archived, boolean classOpen, long graphVersion) {}
    public record Reference(Long id, Long classId, String className, long graphVersion) {}
    public record Usage(Long courseId, Long nodeId, long graphVersion, List<Material> materials,
                        List<Design> designs, List<Reference> references, boolean partial, Long classId) {}

    private final TeacherCourseAccess access;
    private final GraphRevisions revisions;
    private final KnowledgeNodeRepository nodes;
    private final EntityManager em;

    public NodeUsageQuery(TeacherCourseAccess access, GraphRevisions revisions, KnowledgeNodeRepository nodes, EntityManager em) {
        this.access = access;
        this.revisions = revisions;
        this.nodes = nodes;
        this.em = em;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Usage read(String auth, Long courseId, Long nodeId, Long graphVersion, Long classId) {
        Long teacher = access.teacherId(auth);
        var course = access.course(teacher, courseId);
        var members = course.members();
        if (classId != null) {
            var room = members.stream().filter(c -> classId.equals(c.getId())).findFirst()
                    .orElseThrow(() -> new BusinessException(403, "教学班不属于该课程"));
            if (!"OPEN".equals(room.getStatus())) throw new BusinessException(409, "教学班已归档");
            members = List.of(room);
        }
        revisions.check(courseId, graphVersion);
        if (!nodes.courseOf(nodeId).filter(courseId::equals).isPresent())
            throw new BusinessException(404, "本课找不到该知识点");

        var out = new Projection(nodeId, members);
        // LIKE only narrows the candidate set. Resolve exact IDs in the typed JSON fields below.
        String hint = "%" + nodeId + "%";
        out.collect(files(courseId, teacher, classId, out.groups.keySet()).setParameter("hint", hint),
                out.materials, out::material);
        out.collect(em.createQuery("""
                select b.classId, b.content from TeachingNotebook b
                where b.courseId = :course and b.teacherId = :teacher and b.classId in :classes
                  and b.content like :hint order by b.classId
                """, Tuple.class).setParameter("course", courseId).setParameter("teacher", teacher)
                .setParameter("classes", out.groups.keySet()).setParameter("hint", hint), out.designs, out::book);
        if (!out.open.isEmpty()) {
            out.collect(em.createQuery("""
                    select r.id, r.classId, r.graphVersion, r.snapshot from KnowledgeReference r
                    where r.courseId = :course and r.teacherId = :teacher and r.classId in :classes
                      and r.snapshot like :hint order by r.id desc
                    """, Tuple.class).setParameter("course", courseId).setParameter("teacher", teacher)
                    .setParameter("classes", out.open).setParameter("hint", hint), out.references, out::reference);
        }
        return new Usage(courseId, nodeId, graphVersion, out.materials, out.designs, out.references, out.partial, classId);
    }

    // Scope before LIMIT. A course edition lives on its anchor, a legacy file on its own class.
    // The unscoped editor also needs to audit unpublished and archived uses before changing a node.
    private TypedQuery<Tuple> files(Long course, Long teacher, Long room, Set<Long> groups) {
        String fields = """
                select f.id, f.classId, f.resourceTitle, f.knowledgeNodeIdsJson, e.revision, e.audience, e.confirmed
                from CourseResource f left join MaterialEdition e on e.id = f.id
                """;
        String filter = """
                where f.deleted = false and f.knowledgeNodeIdsJson like :hint
                """;
        String order = " order by f.id desc";
        if (room == null)
            return em.createQuery(fields + " and e.courseId = :course " + filter + " and f.classId in :classes" + order,
                    Tuple.class).setParameter("course", course).setParameter("classes", groups);
        return em.createQuery(fields + filter + """
                  and f.uploaderId = :teacher and (
                    (e.id is null and f.classId = :room)
                    or (f.classId = :course and e.courseId = :course
                      and (e.audience = '*' or (e.audience like ',%' and e.audience like :scope)
                        or (e.audience like '*,%' and e.audience not like :scope))
                    ))
                """ + order, Tuple.class).setParameter("course", course).setParameter("teacher", teacher)
                .setParameter("room", room).setParameter("scope", "%," + room + ",%");
    }

    // Bound each source independently so large histories cannot hide uses from another source.
    private static final class Projection {
        private static final ObjectMapper JSON = new ObjectMapper();
        private static final int LIMIT = 40;
        private static final int MAX_ROWS = 400;
        private final long node;
        private final Map<Long,String> groups = new LinkedHashMap<>();
        private final Set<Long> open = new LinkedHashSet<>();
        private final List<Material> materials = new ArrayList<>();
        private final List<Design> designs = new ArrayList<>();
        private final List<Reference> references = new ArrayList<>();
        private boolean partial;
        private int remaining;

        Projection(long node, List<TeachingClass> members) {
            this.node = node;
            for (var group : members) {
                groups.put(group.getId(), group.getClassName());
                if ("OPEN".equals(group.getStatus())) open.add(group.getId());
            }
        }

        void collect(TypedQuery<Tuple> query, List<?> result, Consumer<Tuple> add) {
            remaining = 4_000_000;
            try (var stream = query.setMaxResults(MAX_ROWS + 1).getResultStream()) {
                var it = stream.iterator();
                int count = 0;
                while (it.hasNext()) {
                    if (result.size() >= LIMIT || count++ >= MAX_ROWS || remaining <= 0) {
                        partial = true;
                        break;
                    }
                    add.accept(it.next());
                }
            }
        }

        private JsonNode parse(String value, boolean array) {
            if (value != null && (remaining -= value.length()) >= 0) {
                try {
                    var parsed = JSON.readTree(value);
                    if (parsed != null && (array ? parsed.isArray() : parsed.isObject())) return parsed;
                } catch (JsonProcessingException ignored) {
                    // Keep the rest of the projection available for legacy records.
                }
            }
            partial = true;
            return array ? JSON.createArrayNode() : JSON.createObjectNode();
        }

        private boolean matches(JsonNode ids, String field) {
            if (!ids.isArray()) {
                partial = true;
                return false;
            }
            boolean found = false;
            for (var value : ids) found |= matchesId(field == null ? value : value.path(field));
            return found;
        }

        private boolean matchesId(JsonNode id) {
            if (id.isIntegralNumber() && id.canConvertToLong() && id.longValue() > 0) return id.longValue() == node;
            partial = true;
            return false;
        }

        void material(Tuple row) {
            if (!matches(parse(row.get(3, String.class), true), null)) return;
            String scope = row.get(5, String.class);
            var visible = open.stream().filter(id -> scope == null ? id.equals(row.get(1))
                    : MaterialAccess.visible(scope, Set.of(id)))
                    .map(id -> new Audience(id, groups.get(id))).toList();
            var places = new ArrayList<Place>();
            boolean more = false;
            if (row.get(6) != null) {
                for (var hit : parse(row.get(6, String.class), true)) {
                    if (!matchesId(hit.path("nodeId"))) continue;
                    if (!hit.path("quote").isTextual() || hit.path("quote").textValue().isBlank()) {
                        partial = true;
                        continue;
                    }
                    if (places.size() == 4) { partial = true; more = true; break; }
                    var second = hit.path("second");
                    // Physical identifier within this edition, never the position among the first four hits.
                    var number = hit.path("number");
                    places.add(new Place(hit.path("location").asText(""), second.isInt() ? second.asInt() : null,
                            hit.path("quote").asText(""), number.isInt() && number.intValue() > 0 ? number.intValue() : null));
                }
            }
            materials.add(new Material(row.get(0, Long.class), row.get(2, String.class),
                    row.get(4) == null ? 1 : row.get(4, Integer.class), visible, places, more));
        }

        void book(Tuple row) {
            Long id = row.get(0, Long.class);
            var book = parse(row.get(1, String.class), false);
            if (book.has("draft")) design(id, book.path("draft"), false);
            if (book.has("designs") && !book.path("designs").isArray()) partial = true;
            else for (var saved : book.path("designs")) design(id, saved, true);
        }

        private void design(Long id, JsonNode d, boolean archived) {
            if (!matches(d.path("knowledgeNodeIds"), null)) return;
            if (designs.size() == LIMIT) { partial = true; return; }
            String title = d.path("title").asText("").strip();
            if (title.length() > 160) title = title.substring(0, 160) + "…";
            designs.add(new Design(id, groups.get(id), title, archived, open.contains(id),
                    d.path("graphVersion").asLong(-1)));
        }

        void reference(Tuple row) {
            if (!matches(parse(row.get(3, String.class), false).path("nodes"), "id")) return;
            Long id = row.get(1, Long.class);
            references.add(new Reference(row.get(0, Long.class), id, groups.get(id), row.get(2, Long.class)));
        }
    }
}
