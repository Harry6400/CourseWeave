package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.PythonCourse;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Explicit, write-once Python templates. Preview identifiers are never persisted. */
@Service
public class PythonMap {
    record Topic(String code, String name, String difficulty, String description) {}
    record Link(int source, int target, String kind) {}
    record Definition(List<Topic> topics, List<Link> links) {}
    private static final List<Topic> TOPICS = List.of(
        new Topic("PY01","变量与类型","入门","识别数值、字符串与布尔值。用线路编号 007 说明为什么有些数字需要按文本读取。"),
        new Topic("PY02","列表与字典","入门","用列表保存多条行程，用字典描述一条告警，区分位置索引与字段名。"),
        new Topic("PY03","文件读取","基础","用 read_csv 读取两张表。先核对分隔符、字段类型和日期格式，再讨论如何匹配。"),
        new Topic("PY04","数据框","基础","从记录构造 DataFrame，区分行索引、列名与业务主键，检查列类型。"),
        new Topic("PY05","条件筛选","基础","组合布尔条件找出指定日期的线路，用反例检查括号与缺失值的影响。"),
        new Topic("PY06","缺失值","进阶","对比保留、丢弃和填补缺失值的后果。连接前显式记录空键的处理规则。"),
        new Topic("PY07","多键连接","进阶","同时按线路和日期连接行程与告警。即使输出行数一致，也要用来源行编号排查错配和遗漏。"),
        new Topic("PY08","数据去重","进阶","先明确一条记录代表什么，再选去重字段。同一线路同一天可能存在多条有效告警。"),
        new Topic("PY09","分组聚合","进阶","按线路统计记录数与告警数，区分行数、非空计数和唯一值个数。"),
        new Topic("PY10","结果校验","综合","用空键、重复键和无匹配三组输入检查连接结果，写出可以验证的断言。"),
        new Topic("PY11","告警分析","综合","比较按单键与双键连接的结果，追溯告警编号，并说明哪些差异会影响结论。"),
        new Topic("PY12","数据可视化","综合","选择合适的图形比较各线路告警分布，标明统计口径和缺失范围。"));
    private static Link requires(int from,int to) { return new Link(from,to,"PREREQUISITE"); }
    private static final List<Link> LINKS = List.of(
        requires(1,3),requires(1,4),requires(2,4),requires(2,5),
        requires(3,6),requires(3,7),requires(4,7),requires(4,8),requires(5,9),
        requires(6,10),requires(7,10),requires(7,11),requires(9,12),
        new Link(8,7,"RELATED"),new Link(11,8,"EXPLAINS"),new Link(9,11,"RELATED"));

    private final GraphRevisions revisions;
    private final TeacherCourseAccess access;
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;

    public PythonMap(GraphRevisions revisions, TeacherCourseAccess access,
                     KnowledgeNodeRepository nodes, KnowledgeEdgeRepository edges) {
        this.revisions = revisions;
        this.access = access;
        this.nodes = nodes;
        this.edges = edges;
    }

    private static KnowledgeNode node(Long courseId, Topic topic) {
        var n = new KnowledgeNode();
        n.setCourseId(courseId);
        n.setNodeCode(topic.code());
        n.setNodeName(topic.name());
        n.setDifficulty(topic.difficulty());
        n.setDescription(topic.description());
        n.setSourceType("TEMPLATE");
        n.setStatus("CONFIRMED");
        n.setLevel(0);
        return n;
    }

    private static KnowledgeEdge edge(Link link,List<KnowledgeNode> group) {
        var e = new KnowledgeEdge();
        e.setSourceNodeId(group.get(link.source()-1).getId());
        e.setTargetNodeId(group.get(link.target()-1).getId());
        e.setRelationType(link.kind());
        e.setWeight(BigDecimal.ONE);
        e.setSourceType("TEMPLATE");
        return e;
    }

    private void requirePython(TeacherCourseAccess.Course course) {
        if (!PythonCourse.TITLE.equals(PythonCourse.normalize(course.name())))
            throw new BusinessException(400,"此模板仅供 Python 课程使用");
    }

    private static final Definition LESSON = new Definition(TOPICS, LINKS);
    private static final class CourseEdition {
        static final Definition DEFINITION = PythonAiOutline.extend(PythonCourseOutline.build(TOPICS));
    }

    public record Template(List<KnowledgeNode> nodes, List<KnowledgeEdge> edges) {}

    private static Definition select(String scope) {
        if (scope == null || scope.isBlank() || "lesson".equals(scope)) return LESSON;
        if ("course".equals(scope)) return CourseEdition.DEFINITION;
        throw new BusinessException(400, "请选择首课或整课模板");
    }

    private static Template materialize(Long courseId, Definition definition) {
        var group = definition.topics().stream().map(topic -> node(courseId, topic)).toList();
        for (int i = 0; i < group.size(); i++) group.get(i).setId(-1L - i);
        var rules = new GraphRules.Batch(List.of(), group);
        var links = new ArrayList<KnowledgeEdge>(definition.links().size());
        for (var spec : definition.links()) {
            var relation = edge(spec, group);
            relation.setId(-1L - links.size());
            rules.append(relation);
            if ("CONTAINS".equals(spec.kind())) {
                var child = group.get(spec.target() - 1);
                if (child.getParentId() != null) throw new IllegalStateException("重复指定教学单元");
                child.setParentId(relation.getSourceNodeId());
                child.setLevel(1);
            }
            links.add(relation);
        }
        return new Template(group, List.copyOf(links));
    }

    /** Pure curriculum data. Each invocation returns fresh draft objects, never persisted entities. */
    public static Template courseTemplate(Long courseId) {
        return materialize(courseId, CourseEdition.DEFINITION);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> preview(String auth, Long courseId) {
        return preview(auth, courseId, null);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> preview(String auth, Long courseId, String scope) {
        requirePython(access.course(access.teacherId(auth), courseId));
        var data = materialize(courseId, select(scope));
        return Map.of("courseId", courseId, "graphVersion", revisions.current(courseId),
                "nodes", data.nodes(), "edges", data.edges());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void initialize(String auth, Long courseId, Long expectedVersion) {
        initialize(auth, courseId, expectedVersion, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void initialize(String auth, Long courseId, Long expectedVersion, String scope) {
        if (expectedVersion == null) throw new BusinessException(400, "请指定图谱版本");
        var definition = select(scope);
        requirePython(revisions.beginEdit(auth, courseId, expectedVersion));
        if (!nodes.findByCourseIdAndDeletedFalse(courseId).isEmpty())
            throw new BusinessException(409, "课程已有图谱，请刷新后核对");
        var template = materialize(courseId, definition);

        // Persist the units first. Map temporary IDs to managed instances, never to assumed
        // database offsets: other courses and concurrent transactions share the ID sequence.
        var byTemporaryId = new HashMap<Long, KnowledgeNode>();
        var roots = new ArrayList<KnowledgeNode>();
        var leaves = new ArrayList<KnowledgeNode>();
        for (var point : template.nodes()) {
            byTemporaryId.put(point.getId(), point);
            point.setId(null);
            (point.getParentId() == null ? roots : leaves).add(point);
        }
        nodes.saveAll(roots);
        for (var child : leaves) child.setParentId(byTemporaryId.get(child.getParentId()).getId());
        if (!leaves.isEmpty()) nodes.saveAll(leaves);
        for (var relation : template.edges()) {
            relation.setId(null);
            relation.setSourceNodeId(byTemporaryId.get(relation.getSourceNodeId()).getId());
            relation.setTargetNodeId(byTemporaryId.get(relation.getTargetNodeId()).getId());
        }
        edges.saveAll(template.edges());
    }
}
