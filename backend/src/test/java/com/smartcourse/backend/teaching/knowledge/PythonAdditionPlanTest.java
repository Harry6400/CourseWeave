package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.dto.PythonAdditions.Link;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.smartcourse.backend.teaching.dto.PythonAdditions.Status.CONFLICT;
import static org.assertj.core.api.Assertions.*;

class PythonAdditionPlanTest {
    private KnowledgeNode point(long id, String code) {
        var n = new KnowledgeNode();
        n.setId(id);
        n.setCourseId(1L);
        n.setNodeCode(code);
        n.setNodeName("教学点" + code);
        n.setStatus("CONFIRMED");
        n.setLevel(0);
        return n;
    }

    private KnowledgeEdge edge(long from, long to, String kind) {
        var e = new KnowledgeEdge();
        e.setSourceNodeId(from);
        e.setTargetNodeId(to);
        e.setRelationType(kind);
        e.setWeight(BigDecimal.ONE);
        return e;
    }

    @Test
    void evaluatesTheWholeBatchAgainstOldPathsAndShowsExactlyWhichSuggestionWouldCloseACycle() {
        var template = List.of(point(-1, "A"), point(-2, "B"), point(-3, "C"));
        var offered = List.of(edge(-1, -2, "PREREQUISITE"), edge(-1, -2, "PRECEDES"),
                edge(-2, -3, "PREREQUISITE"), edge(-1, -3, "RELATED"));
        var old = List.of(point(10, "A"), point(30, "C"));
        var stored = List.of(edge(30, 15, "PRECEDES"), edge(15, 10, "PREREQUISITE"));
        var result = PythonAdditionPlan.build(1, 2, List.of("B"), template, offered, old, stored);
        assertThat(result.preview().links()).containsExactly(new Link("A", "B", "PREREQUISITE"));
        assertThat(result.preview().blocked()).singleElement().satisfies(b -> {
            assertThat(b.sourceCode()).isEqualTo("B");
            assertThat(b.targetCode()).isEqualTo("C");
            assertThat(b.reason()).contains("循环");
        });
        assertThat(result.links()).hasSize(1);
        assertThat(result.preview().addedCodes()).containsExactly("B");
        assertThat(result.preview().requiredCodes()).isEmpty();
        assertThat(result.existingIds()).containsEntry("A", 10L).containsEntry("C", 30L);
    }

    @Test
    void fingerprintCoversUnselectedDescriptionsAndWeightsEvenWhenTheResultCountsDoNotChange() {
        var points = List.of(point(-1, "A"), point(-2, "B"));
        var edges = List.of(edge(-1, -2, "RELATED"));
        var before = PythonAdditionPlan.build(1, 2, List.of("A"), points, edges, List.of(), List.of()).preview();
        points.get(1).setDescription("修订讲解");
        var changedText = PythonAdditionPlan.build(1, 2, List.of("A"), points, edges, List.of(), List.of()).preview();
        assertThat(changedText.fingerprint()).isNotEqualTo(before.fingerprint());
        edges.get(0).setWeight(new BigDecimal("0.75"));
        var changedWeight = PythonAdditionPlan.build(1, 2, List.of("A"), points, edges, List.of(), List.of()).preview();
        assertThat(changedWeight.fingerprint()).isNotEqualTo(changedText.fingerprint());
    }

    @Test
    void missingOrCircularHierarchyCannotLeaveAnOrphanAndParentIsOnlyScheduledOnce() {
        var root = point(-1, "U");
        var first = point(-2, "A");
        var second = point(-3, "B");
        first.setParentId(-1L);
        first.setLevel(1);
        second.setParentId(-1L);
        second.setLevel(1);
        var nodes = List.of(first, second, root);
        var edges = List.of(edge(-1, -2, "CONTAINS"), edge(-1, -3, "CONTAINS"));
        var codes = List.of("A", "B");
        var all = PythonAdditionPlan.build(1, 0, codes, nodes, edges, List.of(), List.of()).preview();
        assertThat(all.addedCodes()).containsExactly("U", "A", "B");
        assertThat(all.requiredCodes()).containsExactly("U");
        assertThatThrownBy(() -> PythonAdditionPlan.build(1, 0, codes, nodes, List.of(), List.of(), List.of()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("父级");
        var oldRoot = point(9, "U");
        oldRoot.setParentId(9L);
        var broken = PythonAdditionPlan.build(1, 0, List.of(), nodes, edges, List.of(oldRoot), List.of()).preview();
        assertThat(broken.items()).allMatch(i -> i.status() == CONFLICT);
        root.setParentId(-2L);
        assertThatThrownBy(() -> PythonAdditionPlan.build(1, 0, codes, nodes, edges, List.of(), List.of()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("父级");
    }
}
