package com.smartcourse.backend.teaching.assistant;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AssistantRequests.*;
import com.smartcourse.backend.teaching.dto.KnowledgeReferenceRequest;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.material.EditionService;
import com.smartcourse.backend.teaching.reference.ReferenceService;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.schedule.ScheduleService;
import com.smartcourse.backend.teaching.service.KnowledgeLinkService;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static com.smartcourse.backend.teaching.assistant.ProposalRules.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
public class AssistantService {
    public record GrantInfo(Long id, String label, boolean drafts, Instant expiresAt, Instant revokedAt) {}
    public record IssuedGrant(GrantInfo grant, String token) {}
    public record DraftHeader(Long id, Long courseId, Long classId, Long graphVersion, String title, String kind,
                              String state, String origin, long revision, Long referenceId, Instant changedAt) {}
    public record Receipt(Long id, String state, long revision, boolean replayed) {}
    public record ActionRecord(long revision, String action, String reason, String at) {}
    public record ReferencedNode(Long id, String nodeName) {}
    public record FullDraft(DraftHeader header, Proposal proposal, List<ActionRecord> history,
                            List<ReferencedNode> referencedNodes) {}
    public record HistoricalApproval(long revision, Long referenceId, Proposal proposal) {}
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TeacherCourseAccess access;
    private final KnowledgeLinkService links;
    private final GraphRevisions revisions;
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;
    private final ReferenceService references;
    private final EntityManager em;
    private final ScheduleService schedule;
    private final EditionService editions;

    public AssistantService(TeacherCourseAccess access, KnowledgeLinkService links, GraphRevisions revisions,
                            KnowledgeNodeRepository nodes, KnowledgeEdgeRepository edges, ReferenceService references,
                            EntityManager em, ScheduleService schedule, EditionService editions) {
        this.access=access;
        this.links=links;
        this.revisions=revisions;
        this.nodes=nodes;
        this.edges=edges;
        this.references=references;
        this.em=em;
        this.schedule=schedule;
        this.editions=editions;
    }

    static String digest(String content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    static String write(Object object) {
        try { return JSON.writeValueAsString(object); }
        catch (IOException e) { throw new IllegalStateException("草稿序列化失败",e); }
    }
    static <T> T read(String raw, Class<T> type) {
        try { return JSON.readValue(raw,type); }
        catch (IOException e) { throw new BusinessException(409,"现有记录格式异常，请先检查原稿"); }
    }
    private static List<ActionRecord> history(TeachingProposal draft) {
        if (draft.history==null) return new ArrayList<>();
        try { return JSON.readValue(draft.history, new TypeReference<>(){}); }
        catch (IOException e) { throw new BusinessException(409,"审批记录无法读取"); }
    }
    private static GrantInfo info(AssistantGrant g) {
        return new GrantInfo(g.id,g.label,g.drafts,g.expiresAt,g.revokedAt);
    }
    private static DraftHeader summary(TeachingProposal d) {
        return new DraftHeader(d.id,d.courseId,d.classId,d.graphVersion,d.title,d.kind,d.state,
                d.grantId==null?"WEB":"ASSISTANT",d.revision,d.referenceId,d.changedAt);
    }
    private static Receipt receipt(TeachingProposal d, boolean replayed) {
        return new Receipt(d.id,d.state,d.revision,replayed);
    }
    private static void record(TeachingProposal draft, String action, String reason) {
        draft.revision++;
        draft.changedAt=Instant.now();
        var actions=history(draft);
        actions.add(new ActionRecord(draft.revision,action,text(reason,500,false),draft.changedAt.toString()));
        draft.history=write(actions);
    }
    private static void content(TeachingProposal d, Proposal p) {
        d.title=p.title();
        d.classId=p.classId();
        d.kind=p.kind();
        d.graphVersion=p.graphVersion();
        d.content=write(p);
        require(d.content.length()<=550000,"草稿较大，请分章或分批处理");
    }
    public IssuedGrant issue(String auth,Long courseId,GrantRequest request) {
        var teacher=access.teacherId(auth);
        access.lockCourse(auth,courseId).requireOpen();
        require(request.hours()!=null && Set.of(1,24,168).contains(request.hours()),"授权期限可选 1 小时、1 天或 7 天");
        var grant=new AssistantGrant();
        grant.label=text(request.label(),60,true);
        grant.drafts=request.drafts();
        grant.teacherId=teacher;
        grant.courseId=courseId;
        grant.expiresAt=Instant.now().plusSeconds(request.hours()*3600L);
        byte[] random=new byte[32];
        RANDOM.nextBytes(random);
        String token="cw_"+Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        grant.fingerprint=digest(token);
        em.persist(grant);
        return new IssuedGrant(info(grant),token);
    }
    @Transactional(readOnly=true)
    public List<GrantInfo> grants(String auth,Long course) {
        var teacher=access.requireTeacher(auth,course);
        return em.createQuery("select g from AssistantGrant g where g.teacherId=:t and g.courseId=:c order by g.id desc",AssistantGrant.class)
                .setParameter("t",teacher).setParameter("c",course).getResultStream().map(AssistantService::info).toList();
    }
    public GrantInfo revoke(String auth,Long course,Long id) {
        var teacher=access.requireTeacher(auth,course);
        var g=em.find(AssistantGrant.class,id,LockModeType.PESSIMISTIC_WRITE);
        if (g==null || !g.teacherId.equals(teacher) || !g.courseId.equals(course))
            throw new BusinessException(404,"未找到本课程的授权");
        if (g.revokedAt==null) g.revokedAt=Instant.now();
        return info(g);
    }
    private AssistantGrant checkGrant(String auth,boolean write) {
        if (auth==null || !auth.matches("Bearer cw_[a-zA-Z0-9_-]{43}"))
            throw new BusinessException(401,"请提供文枢课程授权码");
        var query=em.createQuery("select g from AssistantGrant g where g.fingerprint=:key",AssistantGrant.class)
                .setParameter("key",digest(auth.substring(7)));
        if (write) query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        var grant=query.getResultStream().findFirst().orElse(null);
        if (grant==null || grant.revokedAt!=null || !grant.expiresAt.isAfter(Instant.now()))
            throw new BusinessException(401,"授权已失效，请在网页重新连接");
        if (write && !grant.drafts) throw new BusinessException(403,"该连接仅可查阅，不能发送草稿");
        access.requireTeacher(internal(grant),grant.courseId);
        return grant;
    }
    // Internal lookup for this application's existing local identity adapter. Never returned to an agent.
    private static String internal(AssistantGrant grant) { return "Bearer user-"+grant.teacherId; }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> context(String auth) {
        var grant=checkGrant(auth,false);
        var teacher=internal(grant);
        var id=grant.courseId;
        var course=access.visibleCourse(teacher,id);
        var result=new LinkedHashMap<String,Object>();
        result.put("schema","wenshu.context.v1");
        result.put("courseId",id);
        result.put("courseName",course.name());
        result.put("graphVersion",revisions.current(id));
        result.put("canDraft",grant.drafts);
        result.put("expiresAt",grant.expiresAt);
        result.put("classes",course.members().stream().filter(c->"OPEN".equals(c.getStatus()))
                .map(c->Map.of("id",c.getId(),"name",c.getClassName())).toList());
        var valid=new HashSet<Long>();
        result.put("nodes",nodes.findByCourseIdAndDeletedFalse(id).stream().filter(n->"CONFIRMED".equals(n.getStatus()))
                .map(n->{valid.add(n.getId());return Map.of("id",n.getId(),"name",n.getNodeName());}).toList());
        result.put("edges",edges.inCourse(id).stream().filter(e->valid.contains(e.getSourceNodeId())&&valid.contains(e.getTargetNodeId()))
                .map(e->Map.of("source",e.getSourceNodeId(),"target",e.getTargetNodeId(),"type",e.getRelationType())).toList());
        result.put("schedule",schedule.courseLessons(teacher,id).stream()
                .map(l->Map.of("classId",l.classId(),"chapterId",l.chapterId(),"date",l.date(),"time",l.time())).toList());
        result.put("materials",editions.list(teacher,id).stream().filter(s->s.active()&&!s.isDraft())
                .map(s->Map.of("id",s.id(),"revision",s.revision(),"seriesId",s.seriesId(),"audience",s.audience())).toList());
        result.put("preferences",em.createQuery("""
                select p from TeachingProposal p where p.teacherId=:t and p.courseId=:c and p.kind='MEMO'
                and p.state='APPROVED' order by p.changedAt desc""",TeachingProposal.class)
                .setParameter("t",grant.teacherId).setParameter("c",id).getResultStream()
                .map(d->read(d.content,Proposal.class)).filter(p->p.share()&&
                        (p.expiresOn().isBlank()||!LocalDate.parse(p.expiresOn()).isBefore(LocalDate.now())))
                .limit(30).map(p->Map.of("classId",p.classId(),"title",p.title(),"description",p.description(),
                        "expiresOn",p.expiresOn())).toList());
        return result;
    }
    public Receipt agentCreate(String auth,CreateDraft request) {
        var grant=checkGrant(auth,true);
        return create(internal(grant),grant.courseId,grant.id,request);
    }
    @Transactional(readOnly=true)
    public Receipt status(String auth,Long id) {
        var grant=checkGrant(auth,false);
        var d=find(internal(grant),grant.courseId,id);
        if (!grant.id.equals(d.grantId)) throw new BusinessException(404,"该连接未发送过这份草稿");
        return receipt(d,false);
    }
    public Receipt webCreate(String auth,Long courseId,CreateDraft request) {
        return create(auth,courseId,null,request);
    }
    private Receipt create(String auth,Long courseId,Long grantId,CreateDraft request) {
        var teacher=access.teacherId(auth);
        require(request.requestId()!=null && request.requestId().matches("[a-zA-Z0-9._:-]{8,100}"),"请求编号应为 8 到 100 位字母、数字或 ._:-");
        var p=normalized(request.proposal());
        if (grantId!=null && p.share()) throw new BusinessException(403,"只有教师可在审阅时授权共享偏好");
        String key=digest((grantId==null?"web":"grant-"+grantId)+"/"+request.requestId());
        String fingerprint=digest(write(p));
        var locked=access.lockCourse(auth,courseId,p.classId());
        var existing=em.createQuery("""
                select p from TeachingProposal p where p.teacherId=:teacher and p.courseId=:course
                and p.requestKey=:key""",TeachingProposal.class)
                .setParameter("teacher",teacher).setParameter("course",courseId).setParameter("key",key).getResultStream().findFirst();
        if (existing.isPresent()) {
            var previous=existing.get();
            if (!previous.originalHash.equals(fingerprint)) throw new BusinessException(409,"相同请求编号的内容已变化，请预览差异后使用新编号");
            return receipt(previous,true);
        }
        check(locked,p);
        var d=new TeachingProposal();
        d.teacherId=teacher;
        d.courseId=courseId;
        d.grantId=grantId;
        d.requestKey=key;
        d.originalHash=fingerprint;
        d.state="PENDING";
        content(d,p);
        record(d,"CREATE",null);
        em.persist(d);
        return receipt(d,false);
    }
    private void check(TeacherCourseAccess.Course course,Proposal p) {
        if (course.members().stream().noneMatch(c->c.getId().equals(p.classId()) && "OPEN".equals(c.getStatus())))
            throw new BusinessException(409,"班级归属或开放状态已变化");
        revisions.check(course.id(),p.graphVersion());
        links.validateNodes(course.id(),p.knowledgeNodeIds(),"TASK".equals(p.kind()));
    }
    @Transactional(readOnly=true)
    public List<DraftHeader> list(String auth, Long courseId, Long before) {
        var teacher=access.requireTeacher(auth,courseId);
        return em.createQuery("""
                select p.id, p.courseId, p.classId, p.graphVersion, p.title, p.kind, p.state, p.grantId,
                  p.revision, p.referenceId, p.changedAt from TeachingProposal p
                where p.teacherId=:teacher and p.courseId=:course and p.id<:before and p.state<>'FORGOTTEN'
                order by p.id desc""", Object[].class).setParameter("teacher",teacher).setParameter("course",courseId)
                .setParameter("before",before==null?Long.MAX_VALUE:before).setMaxResults(50).getResultStream()
                .map(a->new DraftHeader((Long)a[0],(Long)a[1],(Long)a[2],(Long)a[3],(String)a[4],(String)a[5],
                        (String)a[6],a[7]==null?"WEB":"ASSISTANT",(Long)a[8],(Long)a[9],(Instant)a[10])).toList();
    }
    TeachingProposal find(String auth,Long courseId, Long id) {
        var teacher=access.requireTeacher(auth,courseId);
        var d=em.find(TeachingProposal.class,id);
        if (d==null || !teacher.equals(d.teacherId) || !courseId.equals(d.courseId) || d.state.equals("FORGOTTEN"))
            throw new BusinessException(404,"本课未找到这份草稿");
        return d;
    }
    @Transactional(readOnly=true)
    public FullDraft detail(String auth,Long courseId,Long id) {
        var d=find(auth,courseId,id);
        var snapshot=d.referenceId==null ? List.<ReferencedNode>of()
                : references.get(auth,courseId,d.referenceId).selection().nodes().stream()
                        .map(n->new ReferencedNode(n.id(),n.nodeName())).toList();
        return new FullDraft(summary(d),read(d.content,Proposal.class),history(d),snapshot);
    }
    @Transactional(readOnly=true)
    public HistoricalApproval approved(String auth, Long courseId, Long id, long revision) {
        var d=find(auth,courseId,id);
        var old=em.createQuery("""
                select a from ApprovedProposal a where a.proposalId=:id and a.revision=:rev""",ApprovedProposal.class)
                .setParameter("id",d.id).setParameter("rev",revision).getResultStream().findFirst()
                .orElseThrow(()->new BusinessException(404,"找不到该确认版本，教学偏好不另存正文副本"));
        return new HistoricalApproval(old.revision,old.referenceId,read(old.content,Proposal.class));
    }
    public DraftHeader review(String auth, Long courseId, Long id, ReviewDraft input) {
        access.lockCourse(auth,courseId);
        var d=find(auth,courseId,id);
        if (!Objects.equals(d.revision,input.revision())) throw new BusinessException(409,"草稿已在其他窗口更改，请刷新后核对");
        String action=Objects.toString(input.action(),"");
        switch (action) {
            case "SAVE","APPROVE" -> {
                if (!"PENDING".equals(d.state)) throw new BusinessException(409,"请先重新打开草稿");
                var p=normalized(input.proposal());
                require(p.kind().equals(d.kind) && d.classId.equals(p.classId()),"草稿类型与教学班不可改，请新建草稿");
                check(access.lockCourse(auth,courseId,p.classId()),p);
                content(d,p);
                if (action.equals("APPROVE")) {
                    approvable(p);
                    if (!p.knowledgeNodeIds().isEmpty())
                        d.referenceId=references.confirm(auth,new KnowledgeReferenceRequest(
                                courseId,p.classId(),p.graphVersion(),p.knowledgeNodeIds())).id();
                    d.state="APPROVED";
                }
            }
            case "ARCHIVE" -> {
                require(!d.state.equals("ARCHIVED"),"草稿已经归档");
                d.state="ARCHIVED";
            }
            case "REOPEN" -> {
                require(!d.state.equals("PENDING"),"当前草稿正在审阅");
                if (em.createQuery("select count(o) from TeachingOutcome o where o.proposalId=:id",Long.class)
                        .setParameter("id",id).getSingleResult()>0)
                    throw new BusinessException(409,"该版本已有反馈，请保留原稿并另建变式");
                d.state="PENDING";
                d.referenceId=null;
            }
            case "FORGET" -> {
                require(d.kind.equals("MEMO"),"仅教学偏好可清除");
                d.state="FORGOTTEN";
                d.content=null;
                d.history=null;
                d.title="已清除";
            }
            default -> throw new BusinessException(400,"不支持该审阅操作");
        }
        record(d,action,action.equals("FORGET")?null:input.reason());
        if (action.equals("APPROVE") && !d.kind.equals("MEMO")) em.persist(new ApprovedProposal(d));
        return summary(d);
    }
}
