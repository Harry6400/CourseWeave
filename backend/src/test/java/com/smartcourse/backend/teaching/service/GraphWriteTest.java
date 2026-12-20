package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft.Node;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.knowledge.GraphRules;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GraphWriteTest {
    private final KnowledgeNodeRepository nodes = mock(KnowledgeNodeRepository.class);
    private final AiKnowledgeGraphService generator = mock(AiKnowledgeGraphService.class);
    private final GraphRevisions revisions = mock(GraphRevisions.class);
    private final GraphImportService imports = new GraphImportService(nodes, mock(KnowledgeEdgeRepository.class),
            generator, mock(TeacherCourseAccess.class), revisions);

    private KnowledgeEdge edge(long a, long b, String type) {
        var edge = new KnowledgeEdge();
        edge.setSourceNodeId(a);
        edge.setTargetNodeId(b);
        edge.setRelationType(type);
        edge.setWeight(BigDecimal.ONE);
        return edge;
    }

    @Test
    void transientEdgesAndLegacyParentsParticipateInCycleChecks() {
        var pending = List.of(edge(1,2,"PRECEDES"), edge(2,3,"PREREQUISITE"));
        assertThat(GraphRules.exists(pending,edge(1,2,"PREREQUISITE"))).isTrue();
        assertThatThrownBy(()->GraphRules.checkEdge(pending, edge(3,1,"PREREQUISITE"))).hasMessageContaining("循环");
        var child = new KnowledgeNode();
        child.setParentId(1L);
        child.setId(2L);
        assertThatThrownBy(()->GraphRules.checkEdge(List.of(), edge(2,1,"CONTAINS"),List.of(child)))
                .hasMessageContaining("循环");
    }

    @Test
    void generationRejectsAmbiguousNamesConflictingParentsAndConcurrentEdits() {
        var a = new Node("A","a","","",0,null,null,null);
        var b = new Node("B","b","","",1,"a",null,null);
        var existing = new KnowledgeNode();
        existing.setId(1L);
        existing.setNodeName("B");
        existing.setStatus("CONFIRMED");
        existing.setLevel(1);
        when(nodes.findByCourseIdAndDeletedFalse(1L)).thenReturn(List.of(existing));
        when(generator.generateDraft(1L,null,"范围"))
                .thenReturn(new AiKnowledgeGraphDraft(List.of(a,a),List.of()))
                .thenReturn(new AiKnowledgeGraphDraft(List.of(a,b),List.of()));
        assertThatThrownBy(()->imports.preview("teacher",1L,null,"范围")).hasMessageContaining("多个同名");
        assertThatThrownBy(()->imports.preview("teacher",1L,null,"范围")).hasMessageContaining("父级");
        existing.setNodeName("A");
        assertThatThrownBy(()->imports.preview("teacher",1L,null,"范围")).hasMessageContaining("层级");
        when(revisions.current(1L)).thenReturn(1L,2L);
        assertThatThrownBy(()->imports.preview("teacher",1L,null,"范围")).hasMessageContaining("图谱已更新");
        verify(nodes,never()).save(any(KnowledgeNode.class));
    }
}
