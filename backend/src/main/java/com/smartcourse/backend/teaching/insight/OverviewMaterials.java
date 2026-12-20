package com.smartcourse.backend.teaching.insight;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.teaching.insight.TeachingOverview.Recent;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.time.LocalDateTime;
import java.util.*;

/** Count all files. Bound both the number and size of legacy free-form tag lists inspected per page. */
final class OverviewMaterials {
    record Summary(long count, List<Recent> recent, List<Long> linked, boolean partial) {}
    private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final int MAX_ENCODED = 8192, MAX_ROWS = 5000;
    private final EntityManager em;

    OverviewMaterials(EntityManager em) {
        this.em = em;
    }

    Summary read(List<Long> rooms, Set<Long> known) {
        return read(rooms, known, 5);
    }

    Summary read(List<Long> rooms, Set<Long> known, int recentLimit) {
        long count = em.createQuery("""
                select count(f.id) from CourseResource f where f.deleted = false and f.classId in :rooms
                """, Long.class).setParameter("rooms", rooms).getSingleResult();
        if (count == 0) return new Summary(0, List.of(), List.of(), false);
        var recent = em.createQuery("""
                select f.id, f.resourceTitle, f.fileName, f.createdAt from CourseResource f
                where f.deleted = false and f.classId in :rooms order by f.createdAt desc, f.id desc
                """, Tuple.class).setParameter("rooms", rooms).setMaxResults(recentLimit).getResultList().stream().map(r ->
                    new Recent(r.get(0,Long.class), r.get(1,String.class), r.get(2,String.class),
                            r.get(3,LocalDateTime.class))).toList();
        if (known.isEmpty()) return new Summary(count, recent, List.of(), false);
        var linked = new TreeSet<Long>();
        boolean partial = false;
        int inspected = 0;
        try (var rows = em.createQuery("""
                select case when length(f.knowledgeNodeIdsJson) <= :limit then f.knowledgeNodeIdsJson else null end
                from CourseResource f where f.deleted = false and f.classId in :rooms
                and f.knowledgeNodeIdsJson is not null order by f.id desc
                """, String.class).setParameter("rooms", rooms).setParameter("limit", MAX_ENCODED)
                .setMaxResults(MAX_ROWS + 1).setHint("org.hibernate.fetchSize", 64).getResultStream()) {
            var iter = rows.iterator();
            while (iter.hasNext() && linked.size() < known.size()) {
                if (++inspected > MAX_ROWS) { partial = true; break; }
                if (!collect(iter.next(), known, linked)) partial = true;
            }
        }
        return new Summary(count, recent, List.copyOf(linked), partial && linked.size() < known.size());
    }

    private static boolean collect(String raw, Set<Long> known, Set<Long> linked) {
        if (raw == null) return false;
        if (raw.isBlank()) return true;
        try {
            var tags = JSON.readTree(raw);
            if (tags == null || !tags.isArray()) return false;
            boolean valid = true;
            for (var tag : tags) {
                long id;
                if (tag.isIntegralNumber() && tag.canConvertToLong()) id = tag.longValue();
                else if (tag.isTextual() && tag.textValue().matches("[1-9][0-9]{0,17}"))
                    id = Long.parseLong(tag.textValue());
                else { valid = false; continue; }
                if (known.contains(id)) linked.add(id);
            }
            return valid;
        } catch (JsonProcessingException ex) {
            return false;
        }
    }
}
