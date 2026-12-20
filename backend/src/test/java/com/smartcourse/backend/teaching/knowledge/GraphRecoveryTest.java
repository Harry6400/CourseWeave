package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.GraphRecoveryController;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeEdgeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.PythonCourse;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:graph_foundation;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/teaching-test-uploads",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class GraphRecoveryTest {
    private static final AtomicLong TEACHERS = new AtomicLong(701230L);
    @Autowired TeachingClassRepository rooms;
    @Autowired GraphCommands commands;
    @Autowired GraphRemovals removals;
    @Autowired GraphRecoveryController controller;
    @Autowired GraphRevisions revisions;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired KnowledgeEdgeRepository edges;
    private Long course;
    private String teacher;
    private long version;

    @BeforeEach
    void start() {
        long owner = TEACHERS.incrementAndGet();
        teacher = "Bearer user-" + owner;
        course = createRoom(owner);
    }

    private Long createRoom(long owner) {
        var row = new TeachingClass();
        row.setClassName("图谱恢复班");
        row.setTeacherId(owner);
        row.setCourseInfoJson("{\"courseName\":\"" + PythonCourse.TITLE + "\"}");
        row.setStatus("OPEN");
        row.setSemester("秋");
        return rooms.saveAndFlush(row).getId();
    }

    private long node(String name, Long parent) {
        return commands.createNode(teacher,new CreateKnowledgeNodeRequest(
                course,null,name,name,"说明","基础",null,parent),version++).getId();
    }

    private long connect(long a, long b, String type) {
        return commands.createEdge(teacher,new CreateKnowledgeEdgeRequest(a,b,type,BigDecimal.ONE),version++).getId();
    }

    private GraphRemovals.Summary newest() {
        return controller.page(teacher,course,null).getData().items().get(0);
    }

    @Test
    void returnsExactlyTheActiveIncidentEdgesNeverAnEarlierIntentionalDeletion() {
        long a = node("变量",null), b = node("文件",null), c = node("连接",null);
        long kept = connect(a,b,"PREREQUISITE");
        long old = connect(b,c,"RELATED");
        commands.deleteEdge(teacher,old,version++);
        var earlier = newest();
        commands.deleteNode(teacher,b,version++);
        var last = newest();
        assertThat(last.kind()).isEqualTo("NODE");
        assertThat(last.removedVersion()).isEqualTo(version);
        assertThat(last.edgeCount()).isEqualTo(1);
        var preview = controller.preview(teacher,course,last.id(),version).getData();
        assertThat(preview.node().name()).isEqualTo("文件");
        assertThat(preview.restorable()).isTrue();
        assertThat(preview.edges()).singleElement().satisfies(e->assertThat(e.id()).isEqualTo(kept));
        assertThat(removals.preview(teacher,course,earlier.id(),version).restorable()).isFalse();
        var receipt = controller.restore(teacher,course,last.id(),version++).getData();
        assertThat(receipt.nodeId()).isEqualTo(b);
        assertThat(receipt.graphVersion()).isEqualTo(version);
        assertThat(edges.inCourse(course)).extracting(e->e.getId()).containsExactly(kept);
        assertThat(nodes.findById(b).orElseThrow().getDeleted()).isFalse();
        assertThat(newest()).isEqualTo(earlier);
        assertThatThrownBy(()->removals.restore(teacher,course,last.id(),version)).hasMessageContaining("已恢复");
        assertThat(revisions.current(course)).isEqualTo(version);
        removals.restore(teacher,course,earlier.id(),version++);
        assertThat(edges.inCourse(course)).extracting(e->e.getId()).containsExactly(kept,old);
        assertThat(removals.page(teacher,course,null).items()).isEmpty();
    }

    @Test
    void aNewPrerequisitePathBlocksTheEntireRestoreAndDoesNotAdvanceTheVersion() {
        long a = node("变量",null), b = node("文件",null), c = node("连接",null);
        connect(a,b,"PREREQUISITE");
        connect(b,c,"PREREQUISITE");
        commands.deleteNode(teacher,b,version++);
        var receipt = newest();
        long intervening = connect(c,a,"PREREQUISITE");
        var view = removals.preview(teacher,course,receipt.id(),version);
        assertThat(view.restorable()).isFalse();
        assertThat(view.edges()).anySatisfy(e->assertThat(e.problem()).contains("循环"));
        assertThatThrownBy(()->removals.restore(teacher,course,receipt.id(),version)).hasMessageContaining("冲突");
        assertThat(revisions.current(course)).isEqualTo(version);
        assertThat(nodes.findById(b).orElseThrow().getDeleted()).isTrue();
        assertThat(edges.inCourse(course)).extracting(e->e.getId()).containsExactly(intervening);
        commands.deleteEdge(teacher,intervening,version++);
        removals.restore(teacher,course,receipt.id(),version++);
        assertThat(edges.inCourse(course)).hasSize(2);
    }

    @Test
    void staleForeignAndDuplicateRequestsCannotResurrectRows() {
        long removed = node("文件",null);
        commands.deleteNode(teacher,removed,version++);
        var page = newest();
        long stranger = TEACHERS.incrementAndGet();
        String foreign = "Bearer user-" + stranger;
        long other = createRoom(stranger);
        assertThat(removals.page(foreign,other,null).items()).isEmpty();
        assertThatThrownBy(()->removals.preview(foreign,other,page.id(),0L)).hasMessageContaining("未找到");
        assertThatThrownBy(()->removals.restore(foreign,course,page.id(),version)).isInstanceOf(BusinessException.class);
        node("文件",null);
        assertThatThrownBy(()->removals.restore(teacher,course,page.id(),version-1)).hasMessageContaining("已更新");
        var view = removals.preview(teacher,course,page.id(),version);
        assertThat(view.problems()).anySatisfy(p->assertThat(p).contains("同名"));
        assertThat(view.restorable()).isFalse();
        assertThatThrownBy(()->removals.restore(teacher,course,page.id(),version)).hasMessageContaining("冲突");
        assertThat(nodes.findById(removed).orElseThrow().getDeleted()).isTrue();
    }

    @Test
    void parentMustBeRecoveredFirstAndHasItsOriginalId() {
        long parent = node("表",null), child = node("列",parent);
        commands.deleteNode(teacher,child,version++);
        long childDeletion = newest().id();
        commands.deleteNode(teacher,parent,version++);
        assertThat(removals.preview(teacher,course,childDeletion,version).problems())
                .anySatisfy(p->assertThat(p).contains("先恢复上级"));
        removals.restore(teacher,course,newest().id(),version++);
        removals.restore(teacher,course,childDeletion,version++);
        assertThat(nodes.findById(child).orElseThrow().getParentId()).isEqualTo(parent);
        assertThat(edges.inCourse(course)).hasSize(1);
    }

    @Test
    void twoTeachersTabsCannotRestoreTheSameOperationTwice() throws Exception {
        long point = node("校验",null);
        commands.deleteNode(teacher,point,version++);
        long receipt = newest().id();
        var pool = Executors.newFixedThreadPool(2);
        var gate = new CyclicBarrier(2);
        Callable<Integer> task = ()->{
            gate.await(10,TimeUnit.SECONDS);
            try {
                removals.restore(teacher,course,receipt,version);
                return 200;
            } catch (BusinessException ex) {
                return ex.getCode();
            }
        };
        try {
            var one = pool.submit(task);
            var two = pool.submit(task);
            assertThat(List.of(one.get(15,TimeUnit.SECONDS),two.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
            assertThat(revisions.current(course)).isEqualTo(version+1);
        } finally { pool.shutdownNow(); }
    }
}
