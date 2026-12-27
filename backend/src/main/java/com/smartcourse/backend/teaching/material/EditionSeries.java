package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.material.MaterialEditionRepository.Info;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess.Course;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * A file's previousId records its origin, not an instruction to retire that file for every room.
 * Resolve the series in one metadata query. No file contents, evidence or private keys are loaded.
 */
record EditionSeries(long id, String stamp, List<Info> rows) {
    static List<EditionSeries> read(Course course, List<Info> metadata) {
        var byId = new HashMap<Long, Long>();
        var groups = new LinkedHashMap<Long,List<Info>>();
        // Parents precede their children, including records created before class-specific editions.
        for (Info row : metadata) {
            Long parent = row.getPreviousId();
            long root = parent == null ? row.getId() : byId.getOrDefault(parent, parent);
            byId.put(row.getId(), root);
            groups.computeIfAbsent(root, ignored -> new ArrayList<>()).add(row);
        }
        String roomState = digest(course.id() + ":" + course.members().stream()
                .map(c -> c.getId() + "/" + c.getStatus() + "/" + c.getClassName()).collect(Collectors.joining("\n")));
        return groups.entrySet().stream().map(entry -> {
            String state = entry.getValue().stream()
                    .map(r -> r.getId() + "/" + r.getLockVersion() + "/" + r.getDeleted() + "/" + r.getAudience())
                    .collect(Collectors.joining("|"));
            return new EditionSeries(entry.getKey(), digest(roomState + ":" + state), entry.getValue());
        }).toList();
    }

    private static String digest(String data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    int nextRevision() {
        return rows.stream().mapToInt(Info::getRevision).max().orElse(0) + 1;
    }

    void verify(String expected) {
        // A pre-upgrade single edition can still be replaced with the old previousVersion protocol.
        // A client unaware of parallel versions may never silently displace a different classroom.
        if (expected == null && rows.size() == 1) return;
        if (!stamp.equals(expected)) throw new BusinessException(409, "资料版本或采用班级已变化，请刷新后重新核对");
    }

    boolean restorable(Info row) {
        if (!Boolean.TRUE.equals(row.getManaged()) || EditionService.DRAFT.equals(row.getAudience())) return false;
        if (!row.getDeleted() || Boolean.TRUE.equals(row.getRetired())) return true;
        // A superseded, pre-upgrade file was soft-deleted without a retired flag.
        return row.getRetired() == null && rows.stream().anyMatch(child -> row.getId().equals(child.getPreviousId()));
    }

    /** Internal form: '*' is a course default; '*,4,9,' excludes 4 and 9 but keeps future classes. */
    static boolean future(String scope) {
        return "*".equals(scope) || scope != null && scope.startsWith("*,");
    }

    static String display(String scope, Course course) {
        if (!future(scope) || "*".equals(scope)) return scope;
        return explicit(course.members().stream().map(c -> c.getId())
                .filter(id -> MaterialAccess.visible(scope, Set.of(id))).toList());
    }

    static String explicit(Collection<Long> ids) {
        if (ids.isEmpty()) return "";
        return "," + ids.stream().distinct().sorted().map(String::valueOf).collect(Collectors.joining(",")) + ",";
    }

    private static Set<Long> ids(String scope) {
        var ids = new TreeSet<Long>();
        for (String token : scope.split(",")) {
            if (token.isEmpty() || token.equals("*")) continue;
            try { ids.add(Long.valueOf(token)); }
            catch (NumberFormatException e) { throw new BusinessException(409, "原资料范围无法识别，请先核对"); }
        }
        return ids;
    }

    /** Returns null if every recipient moved to the replacement. Draft publication never displaces readers. */
    static String without(String old, String next) {
        if (EditionService.DRAFT.equals(next) || EditionService.DRAFT.equals(old)) return old;
        if ("*".equals(next)) return null;
        Set<Long> before = ids(old), target = ids(next);
        if (future(next)) {
            if (future(old)) target.removeAll(before);
            else target.retainAll(before);
            return target.isEmpty() ? null : explicit(target);
        }
        if (future(old)) {
            before.addAll(target);
            return "*" + explicit(before);
        }
        before.removeAll(target);
        return before.isEmpty() ? null : explicit(before);
    }

    static String add(String scope, List<Long> rooms) {
        var ids = ids(scope);
        if (future(scope)) {
            ids.removeAll(rooms);
            return ids.isEmpty() ? "*" : "*" + explicit(ids);
        }
        ids.addAll(rooms);
        return explicit(ids);
    }
}
