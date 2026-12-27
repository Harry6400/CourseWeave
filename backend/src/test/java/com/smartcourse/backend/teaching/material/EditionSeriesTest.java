package com.smartcourse.backend.teaching.material;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class EditionSeriesTest {
    // Similar IDs catch accidental substring matches. The fourth room is created after publication.
    private static final List<Long> CURRENT = List.of(1L, 11L, 101L);
    private static final List<Long> ALL = List.of(1L, 11L, 101L, 1001L);

    private static List<Long> subset(int mask) {
        var selected = new ArrayList<Long>();
        for (int i = 0; i < CURRENT.size(); i++) if ((mask & (1 << i)) != 0) selected.add(CURRENT.get(i));
        return selected;
    }

    private static List<String> scopes() {
        var scopes = new ArrayList<>(List.of("*", EditionService.DRAFT));
        for (int mask = 1; mask < 8; mask++) {
            String ids = EditionSeries.explicit(subset(mask));
            scopes.add(ids);
            scopes.add("*" + ids);
        }
        return scopes;
    }

    @Test void displacingAndRestoringRoomsPreserveAllOtherAssignmentsIncludingTheDefault() {
        for (String current : scopes()) {
            for (String target : scopes()) {
                String after = EditionSeries.without(current, target);
                for (long id : ALL) {
                    Set<Long> room = Set.of(id);
                    boolean original = MaterialAccess.visible(current, room);
                    boolean moved = MaterialAccess.visible(target, room);
                    assertThat(MaterialAccess.visible(after, room)).as("%s minus %s, room %d", current, target, id)
                            .isEqualTo(original && !moved);
                }
            }
            if (EditionService.DRAFT.equals(current)) continue;
            for (int mask = 1; mask < 8; mask++) {
                var selection = subset(mask);
                String after = EditionSeries.add(current, selection);
                for (long id : ALL) {
                    Set<Long> room = Set.of(id);
                    assertThat(MaterialAccess.visible(after, room)).as("%s plus %s, room %d", current, selection, id)
                            .isEqualTo(MaterialAccess.visible(current, room) || selection.contains(id));
                }
            }
        }
    }
}
