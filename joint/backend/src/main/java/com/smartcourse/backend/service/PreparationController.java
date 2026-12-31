package com.smartcourse.backend.service;

import com.smartcourse.backend.common.*;
import com.smartcourse.backend.entity.*;
import com.smartcourse.backend.repository.*;
import com.smartcourse.backend.dto.AssistantRequests.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.security.SecureRandom;
import java.util.*;
import java.time.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.*;
import static com.smartcourse.backend.service.TeachingWorkspace.*;

/** All agent operations recheck a course grant. Only teacher sessions can adopt and publish. */
@RestController
@RequestMapping("/api/knowledge/v1/assistant")
@Transactional(isolation=Isolation.READ_COMMITTED)
public class PreparationController {
    private final TeachingWorkspace ws;
    private final UserRepository users;
    private final QuestionRepository bank;
    private final PaperEditingService papers;
    private final AgentEvidence evidence;
    private final SecureRandom random=new SecureRandom();
    PreparationController(TeachingWorkspace ws,UserRepository users,QuestionRepository bank,PaperEditingService papers,AgentEvidence evidence){
        this.evidence=evidence;
        this.ws=ws;this.users=users;this.bank=bank;this.papers=papers;
    }
    private String nonce(){
        var bytes=new byte[32];random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    TeachingRecord grant(String auth,String operation){
        if(auth==null||!auth.matches("Bearer cw_[A-Za-z0-9_-]{43}")) throw new BusinessException(401,"请使用文枢 API 密钥");
        var row=active(digest(auth.substring(7)));
        var meta=(com.fasterxml.jackson.databind.node.ObjectNode)data(row);
        meta.put("lastUsedAt",LocalDateTime.now().toString());
        var log=meta.withArray("recent");
        log.addObject().put("at",meta.path("lastUsedAt").asText()).put("operation",operation);
        while(log.size()>20)log.remove(0);
        row.payload=encode(meta);
        return row;
    }
    TeachingRecord active(String key){
        var g=ws.records.findLockedByKindAndRecordKey("GRANT",key)
            .filter(v->!v.getDeleted() && (v.expires==null || v.expires.isAfter(LocalDateTime.now())) && !data(v).path("disabled").asBoolean() && ws.course.courseId().equals(v.course))
            .orElseThrow(()->new BusinessException(401,"API 密钥已停用、撤销或过期"));
        users.findByIdAndDeletedFalse(g.teacher).filter(u->"TEACHER".equals(u.getUserType())&&"ENABLED".equals(u.getStatus()))
            .orElseThrow(ClassAccess::denied);
        return g;
    }
    @PostMapping("/grants")
    public ApiResponse<?> connect(@RequestBody GrantRequest r){
        // An explicit zero selects a persistent key. Existing short-lived clients keep their expiry.
        check(r.hours()!=null && Set.of(0,1,24,168).contains(r.hours()),"请选择有效期");
        int level=r.level()==null?(Boolean.TRUE.equals(r.previewOnly())?2:1):r.level();
        check(level>=1 && level<=4,"请选择权限等级");
        var ids=r.classIds()==null?List.<Long>of():r.classIds();
        check(level<3 || !ids.isEmpty(),"学情权限须指定教学班");
        var allowed=ws.rooms(ws.access.teacherId()).stream().filter(c->"OPEN".equals(c.getStatus()) && !"IMPORTED".equals(c.getClassType())).map(c->c.getId()).toList();
        check(ids.size()<=allowed.size() && allowed.containsAll(ids),"请核对授权班级");
        var token="cw_"+nonce();
        var row=ws.save(ws.access.teacherId(),"GRANT",digest(token),
            Map.of("label",ProposalRules.text(r.label(),60,true),"preview",level>=2,"level",level,"classIds",ids,
                   "suffix",token.substring(token.length()-4),"disabled",false),
            r.hours()==0?null:LocalDateTime.now().plusHours(r.hours()));
        var result=new LinkedHashMap<String,Object>();
        result.put("token",token); result.put("id",row.getId()); result.put("expiresAt",row.expires);
        return ApiResponse.success(result);
    }
    @GetMapping("/grants")
    public ApiResponse<?> grants(){
        return ApiResponse.success(ws.mine(ws.access.teacherId(),"GRANT").stream()
            .filter(g->g.expires==null || g.expires.isAfter(LocalDateTime.now()))
            .map(g->{
                var item=new LinkedHashMap<String,Object>();
                item.put("id",g.getId()); item.put("createdAt",g.getCreatedAt());
                item.put("expiresAt",g.expires); item.put("grant",body(g));
                return item;
            }).toList());
    }
    TeachingRecord owned(Long id){
        return ws.records.findLockedByIdAndTeacherAndCourseAndKindAndDeletedFalse(id,ws.access.teacherId(),ws.course.courseId(),"GRANT")
            .orElseThrow(ClassAccess::denied);
    }
    public record KeyState(Boolean enabled) {}
    @PostMapping("/grants/{id}/state")
    public ApiResponse<?> changeState(@PathVariable Long id,@RequestBody KeyState state){
        check(state.enabled()!=null,"请指定密钥状态");
        var row=owned(id);
        var meta=(com.fasterxml.jackson.databind.node.ObjectNode)data(row);
        meta.put("disabled",!state.enabled());
        meta.put("policyVersion",meta.path("policyVersion").asLong()+1);
        row.payload=encode(meta);
        return ApiResponse.success();
    }
    @DeleteMapping("/grants/{id}")
    public ApiResponse<?> revoke(@PathVariable Long id){
        owned(id).setDeleted(true);
        return ApiResponse.success();
    }
    static int level(TeachingRecord g){
        var meta=data(g);
        return meta.path("level").asInt(meta.path("preview").asBoolean()?2:1);
    }
    private static boolean allows(TeachingRecord g,long id){
        var ids=data(g).path("classIds");
        if(ids.isEmpty())return level(g)<3;
        for(var v:ids)if(v.asLong()==id)return true;
        return false;
    }
    @PostMapping("/agent/evidence")
    public ApiResponse<?> evidence(@RequestHeader("Authorization") String auth,@RequestBody AgentEvidence.Query q){
        check(q.classId()!=null && q.view()!=null && q.view().matches("[a-z]{1,16}"),"需要班级和查询类型");
        var g=grant(auth,q.view()+" #"+q.classId());
        if(!data(g).has("level") || !allows(g,q.classId()))throw ClassAccess.denied();
        var room=ws.rooms(g.teacher).stream().filter(c->c.getId().equals(q.classId()) && "OPEN".equals(c.getStatus()) && !"IMPORTED".equals(c.getClassType())).findFirst().orElseThrow(ClassAccess::denied);
        return ApiResponse.success(evidence.read(room,level(g),q));
    }
    @GetMapping("/agent/context")
    public ApiResponse<?> context(@RequestHeader("Authorization") String auth){
        var g=grant(auth,"context");var snap=ws.snapshot();
        var result=new LinkedHashMap<String,Object>();
        result.put("schema","wenshu.context.v1");result.put("courseId",g.course);
        result.put("courseName",PythonCourseService.NAME);result.put("graphVersion",snap.version());
        result.put("topicInput","names");result.put("canDraft",false);result.put("canPreview",data(g).path("preview").asBoolean());
        result.put("expiresAt",g.expires==null?null:g.expires.atZone(ZoneId.systemDefault()).toInstant().toString());
        result.put("level",level(g));result.put("grantId",g.getId());
        var rooms=ws.rooms(g.teacher).stream().filter(r->"OPEN".equals(r.getStatus()) && allows(g,r.getId()) && !"IMPORTED".equals(r.getClassType())).toList();
        result.put("classes",rooms.stream().map(r->Map.of("id",r.getId(),"name",r.getClassName())).toList());
        result.put("nodes",snap.nodes().stream().map(n->Map.of("id",n.getId(),"name",n.getNodeName())).toList());
        result.put("edges",snap.edges().stream().map(e->Map.of("source",e.getSourceNodeId(),"target",e.getTargetNodeId(),"type",e.getRelationType())).toList());
        var lessons=new ArrayList<Object>();var materials=new ArrayList<Object>();
        for(var rec:ws.mine(g.teacher,"LESSON")){
            var item=data(rec);long room=item.path("classId").asLong();
            if(rooms.stream().noneMatch(r->r.getId()==room))continue;
            var start=LocalDateTime.parse(item.path("start").asText());
            var chapter=snap.nodes().stream().filter(n->n.getId()==item.path("nodeId").asLong()).map(KnowledgeNode::getCatalogNodeId).filter(Objects::nonNull).findFirst();
            var lesson=new LinkedHashMap<String,Object>();lesson.put("classId",room);lesson.put("chapterId",chapter.orElse(null));
            lesson.put("title",item.path("title").asText());lesson.put("nodeId",item.path("nodeId").asLong());
            lesson.put("end",item.path("end").asText());
            lesson.put("date",start.toLocalDate().toString());lesson.put("time",start.toLocalTime().toString());lessons.add(lesson);
            if(item.hasNonNull("resourceId"))materials.add(Map.of("id",item.get("resourceId").asLong(),"revision",item.get("revision").asLong(),"seriesId",rec.getId(),"audience",","+room+","));
        }
        result.put("schedule",lessons);result.put("materials",materials);result.put("preferences",List.of());
        return ApiResponse.success(result);
    }
    private List<CreateDraft> validate(Long teacher,List<CreateDraft> drafts){
        check(drafts!=null&&!drafts.isEmpty()&&drafts.size()<=10,"每次可预览 1 至 10 份");
        var rooms=ws.rooms(teacher);var snap=ws.snapshot();
        var ids=new HashSet<Long>();snap.nodes().forEach(n->ids.add(n.getId()));
        var items=new ArrayList<CreateDraft>();var keys=new HashSet<String>();
        for(var d:drafts){
            check(d!=null && d.requestId()!=null && d.requestId().matches("[a-zA-Z0-9_-]{8,96}")&&keys.add(d.requestId()),"请求编号无效或重复");
            var p=ProposalRules.normalized(d.proposal());
            if(p.graphVersion()!=snap.version())throw new BusinessException(409,"图谱已变化，请用当前课程重新组卷");
            if(rooms.stream().noneMatch(r->"OPEN".equals(r.getStatus()) && r.getId().equals(p.classId())))throw ClassAccess.denied();
            if(!ids.containsAll(p.knowledgeNodeIds())||p.share())throw new BusinessException(422,"请核对知识点与共享范围");
            items.add(new CreateDraft(d.requestId(),p));
        }
        return items;
    }
    @PostMapping("/agent/previews")
    public ApiResponse<?> stage(@RequestHeader("Authorization") String auth,@RequestBody List<CreateDraft> drafts){
        ws.binding.lock();
        var g=grant(auth,"preview");
        if(!data(g).path("preview").asBoolean())throw ClassAccess.denied();
        var items=validate(g.teacher,drafts);
        for(var d:items){
            if(!allows(g,d.proposal().classId()))throw ClassAccess.denied();
            if(level(g)>=3 && "PAPER".equals(d.proposal().kind()))ProposalRules.approvable(d.proposal());
        }
        String key=digest(g.recordKey+encode(items));
        var batch=ws.records.findByTeacherAndCourseAndKindAndRecordKey(g.teacher,g.course,"BATCH",key)
            .orElseGet(()->ws.save(g.teacher,"BATCH",key,Map.of("grant",g.recordKey,"items",items),g.expires));
        if(g.expires==null)batch.expires=LocalDateTime.now().plusDays(7);
        return ApiResponse.success(Map.of("size",items.size(),"batchId",key,"expiresAt",batch.expires.atZone(ZoneId.systemDefault()).toInstant().toString()));
    }
    private List<CreateDraft> batch(Long teacher,String ticket){
        JsonNode stored=data(ws.find(teacher,"BATCH",ticket));
        if(!active(stored.path("grant").asText()).teacher.equals(teacher))throw ClassAccess.denied();
        return List.of(JSON.convertValue(stored.get("items"),CreateDraft[].class));
    }
    /** A teacher may return to the inbox without copying a batch URL through chat. */
    @GetMapping("/previews")
    public ApiResponse<?> pending(){
        var teacher=ws.access.teacherId();
        var now=LocalDateTime.now();
        var grants=new HashSet<String>();
        for(var g:ws.mine(teacher,"GRANT"))
            if((g.expires==null || g.expires.isAfter(now)) && !data(g).path("disabled").asBoolean())grants.add(g.recordKey);
        var rooms=new HashSet<Long>();
        for(var c:ws.rooms(teacher))if("OPEN".equals(c.getStatus()))rooms.add(c.getId());
        var confirmed=new HashSet<String>();
        for(var r:ws.mine(teacher,"RECEIPT"))confirmed.add(r.recordKey);
        var reviews=new HashMap<String,Long>();
        for(var r:ws.mine(teacher,"REVIEW"))reviews.put(r.recordKey,r.getId());
        var result=new ArrayList<Object>();
        for(var b:ws.mine(teacher,"BATCH")){
            if(b.expires==null || !b.expires.isAfter(now))continue;
            var payload=data(b);
            var grant=payload.path("grant").asText();
            var items=payload.path("items");
            if(!grants.contains(grant) || items.isEmpty())continue;
            boolean visible=true,allSent=true;
            for(var d:items){
                if(!rooms.contains(d.path("proposal").path("classId").asLong()))visible=false;
                if(!confirmed.contains(grant+"-"+reviews.get(d.path("requestId").asText())))allSent=false;
            }
            if(!visible || allSent)continue;
            var first=items.get(0).path("proposal");
            result.add(Map.of("batchId",b.recordKey,"title",first.path("title").asText(),"classId",
                first.path("classId").asLong(),"size",items.size(),"expiresAt",b.expires));
            if(result.size()>=30)break;
        }
        return ApiResponse.success(result);
    }
    @GetMapping("/previews/{ticket}")
    public ApiResponse<?> review(@PathVariable String ticket){
        return ApiResponse.success(validate(ws.access.teacherId(),batch(ws.access.teacherId(),ticket)));
    }
    @PostMapping("/previews/{ticket}/confirm")
    public ApiResponse<?> confirm(@PathVariable String ticket){
        ws.binding.lock();
        var teacher=ws.access.teacherId();
        var drafts=batch(teacher,ticket);
        var answer=send(teacher,drafts);
        String grantKey=data(ws.find(teacher,"BATCH",ticket)).path("grant").asText();
        for(var draft:drafts){
            var review=ws.find(teacher,"REVIEW",draft.requestId());
            var key=grantKey+"-"+review.getId();
            if(ws.records.findByTeacherAndCourseAndKindAndRecordKey(teacher,review.course,"RECEIPT",key).isEmpty())
                ws.save(teacher,"RECEIPT",key,Map.of("review",review.getId()),active(grantKey).expires);
        }
        return answer;
    }

    @GetMapping("/agent/drafts/{id}")
    public ApiResponse<?> status(@RequestHeader("Authorization") String auth,@PathVariable Long id){
        var g=grant(auth,"status");
        ws.find(g.teacher,"RECEIPT",g.recordKey+"-"+id);
        var review=ws.records.findById(id).filter(r->r.teacher.equals(g.teacher) && r.course.equals(g.course)
                && "REVIEW".equals(r.kind) && !r.getDeleted()).orElseThrow(ClassAccess::denied);
        var rooms=ws.rooms(g.teacher);
        if(rooms.stream().noneMatch(c->c.getId()==data(review).path("classId").asLong()))throw ClassAccess.denied();
        boolean adopted=ws.records.findByTeacherAndCourseAndKindAndRecordKey(g.teacher,g.course,"PAPER",review.recordKey).isPresent();
        return ApiResponse.success(Map.of("id",id,"state",adopted?"APPROVED":"PENDING","revision",adopted?2:1));
    }
    @PostMapping("/review")
    public ApiResponse<?> webReview(@RequestBody List<CreateDraft> drafts){
        ws.binding.lock();return send(ws.access.teacherId(),drafts);
    }
    private ApiResponse<?> send(Long teacher,List<CreateDraft> drafts){
        var receipts=new ArrayList<Long>();
        for(var d:validate(teacher,drafts)){
            ProposalRules.approvable(d.proposal());
            var record=ws.records.findByTeacherAndCourseAndKindAndRecordKey(teacher,ws.course.courseId(),"REVIEW",d.requestId())
                .orElseGet(()->ws.save(teacher,"REVIEW",d.requestId(),d.proposal(),null));
            if(!record.payload.equals(encode(d.proposal())))throw new BusinessException(409,"同一请求的内容已变化");
            receipts.add(record.getId());
        }
        return ApiResponse.success(Map.of("draftIds",receipts,"published",false));
    }
    /** A separate teacher action, never reachable with a preview grant. */
    @PostMapping("/reviews/{id}/paper")
    public ApiResponse<?> paper(@PathVariable Long id){
        ws.binding.lock();
        Long teacher=ws.access.teacherId();
        var review=ws.records.findById(id).filter(r->r.teacher.equals(teacher) && r.course.equals(ws.course.courseId())
            && "REVIEW".equals(r.kind) && !r.getDeleted()).orElseThrow(ClassAccess::denied);
        var p=JSON.convertValue(data(review),Proposal.class);
        ws.access.manage(p.classId());
        var previous=ws.records.findByTeacherAndCourseAndKindAndRecordKey(teacher,review.course,"PAPER",review.recordKey);
        if(previous.isPresent())return ApiResponse.success(body(previous.get()));
        check("PAPER".equals(p.kind()),"请选择组卷记录");
        validate(teacher,List.of(new CreateDraft(review.recordKey,p)));
        ProposalRules.approvable(p);
        var entries=new ArrayList<PaperEditingService.Entry>();
        for(var q:p.questions())if(q.selected()){
            Question item;
            if(q.source().matches("题库 #[0-9]{1,18}")){
                long qid=Long.parseLong(q.source().substring(4));
                item=bank.findById(qid).filter(x->QuestionRules.readable(x,teacher,review.course,ws.access.classIds()))
                    .filter(QuestionRules::usable).orElseThrow(ClassAccess::denied);
                var ids=ws.binding.questionNodes(List.of(qid)).getOrDefault(qid,List.of());
                if(!q.type().equals(item.getQuestionType()) || !q.stem().equals(item.getStem().strip())
                    || !q.answer().equals(QuestionRules.answer(item).strip()) || !q.options().equals(QuestionRules.options(item))
                    || !q.analysis().equals(Objects.toString(item.getAnalysis(),"").strip())
                    || !new HashSet<>(ids).equals(new HashSet<>(q.knowledgeNodeIds())))
                    throw new BusinessException(409,"原题已更新，请重新生成预览");
            }else{
                check(!"CODING".equals(q.type()),"编程题请在题库补全判题配置");
                item=new Question();
                item.setCreatedBy(teacher);item.setCourseId(review.course);item.setQuestionType(q.type());
                item.setStem(q.stem());item.setOptionsJson(QuestionRules.json(q.options()));
                item.setAnswerJson(QuestionRules.json(q.answer()));item.setAnalysis(q.analysis());
                item.setScore(q.points());item.setStatus("PUBLISHED");item.setDifficulty("MEDIUM");
                QuestionRules.prepare(item);
                bank.save(item);ws.binding.saveQuestion(item,q.knowledgeNodeIds(),true);
            }
            entries.add(new PaperEditingService.Entry(item.getId(),q.points(),null,null));
        }
        // An authored diagnostic can contain solutions in the follow-up plan. Keep it in teacher review only.
        var instructions=p.questions().stream().anyMatch(q->"外部助手原创".equals(q.source()))
                ?p.aiPolicy():p.aiPolicy()+"\n"+p.probe();
        var form=new PaperEditingService.Form(p.title(),p.minutes(),instructions,"MANUAL","DRAFT",null,null,p.classId(),entries,null);
        var saved=papers.save(null,form);
        var result=Map.of("paperId",saved.getId(),"status",saved.getStatus());
        ws.save(teacher,"PAPER",review.recordKey,result,null);
        return ApiResponse.success(result);
    }
    @GetMapping("/reviews")
    public ApiResponse<?> reviews(){
        var teacher=ws.access.teacherId();var rooms=ws.rooms(teacher);
        return ApiResponse.success(ws.mine(teacher,"REVIEW").stream()
            .filter(r->rooms.stream().anyMatch(c->c.getId()==data(r).path("classId").asLong()))
            .map(r->Map.of("id",r.getId(),"proposal",body(r),"requestId",r.recordKey)).toList());
    }
    @GetMapping("/version")
    public ApiResponse<?> version(){ws.access.teacherId();return ApiResponse.success(ws.snapshot().version());}
}
