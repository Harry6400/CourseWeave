package com.smartcourse.backend.service;

import com.smartcourse.backend.entity.*;
import com.smartcourse.backend.repository.*;
import java.util.*;
import java.util.stream.Collectors;
import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.PageRequest;
import static com.smartcourse.backend.service.TeachingWorkspace.*;

/** Only explicit projections leave this boundary. Never serialize the entity, learner rows or file URLs. */
@Service
public class AgentEvidence {
    public record Query(Long classId,String view,Long nodeId,Long studentId,Long taskId,Integer page) {}
    private final KnowledgeMasteryService mastery;
    private final ClassroomChecks checks;
    private final LearningTaskRepository tasks;
    private final TaskSubmissionRepository submissions;
    private final GradeItemRepository grades;
    private final CourseResourceRepository resources;
    private final QuestionRepository bank;
    private final TeachingWorkspace ws;
    AgentEvidence(KnowledgeMasteryService mastery,ClassroomChecks checks,LearningTaskRepository tasks,
            TaskSubmissionRepository submissions,GradeItemRepository grades,CourseResourceRepository resources,
            QuestionRepository bank,TeachingWorkspace ws){
        this.mastery=mastery;this.checks=checks;this.tasks=tasks;this.submissions=submissions;
        this.grades=grades;this.resources=resources;this.bank=bank;this.ws=ws;
    }
    private static Object page(List<?> items,int p){
        return Map.of("page",p,"total",items.size(),"rows",items.stream().skip((p-1L)*30).limit(30).toList(),"more",p*30<items.size());
    }
    Object read(TeachingClass room,int level,Query q){
        var cid=room.getId();
        var teacher=room.getTeacherId();
        int p=q.page()==null?1:q.page();
        check(p>=1 && p<=10000,"分页超出范围");
        if(q.view().equals("resources")){
            return page(resources.findByClassIdAndDeletedFalse(cid).stream().filter(r->Objects.equals(teacher,r.getUploaderId()))
                .filter(r->q.nodeId()==null || KnowledgeBindingService.parse(r.getKnowledgeNodeIdsJson()).contains(q.nodeId()))
                .map(r->Map.of("id",r.getId(),"title",r.getResourceTitle(),"type",r.getResourceType(),
                    "nodes",KnowledgeBindingService.parse(r.getKnowledgeNodeIdsJson()))).toList(),p);
        }
        if(level<3 || (level<4 && (q.studentId()!=null || q.view().equals("roster") || q.view().equals("student"))))
            throw ClassAccess.denied();
        if(q.view().equals("roster"))return page(mastery.learners(cid).stream().map(s->Map.of("studentId",s.id(),"name",s.name())).toList(),p);
        if(q.view().equals("bank")){
            var rows=bank.pageForTeacher(teacher,room.getCourseId(),Set.of(cid),PageRequest.of(p-1,30));
            var ids=ws.binding.questionNodes(rows.stream().map(Question::getId).toList());
            return Map.of("page",p,"more",rows.hasNext(),"rows",rows.stream().filter(QuestionRules::usable)
                .map(r->Map.of("id",r.getId(),"type",r.getQuestionType(),"stem",r.getStem(),
                    "nodes",ids.getOrDefault(r.getId(),List.of()))).toList());
        }
        var visible=tasks.findByClassIdAndDeletedFalse(cid).stream()
            .filter(t->!"DRAFT".equals(t.getStatus()) && (t.getCreatorId()==null || teacher.equals(t.getCreatorId()))).toList();
        var out=new LinkedHashMap<String,Object>();
        out.put("classId",cid);
        if(q.view().equals("history")){
            var used=new LinkedHashSet<String>();
            int unavailable=0;
            for(var t:visible){
                if(!"EXAM".equals(t.getTaskType()) || t.getPaperId()==null)continue;
                var pub=publications.findById(t.getId()).filter(v->cid.equals(v.getClassId()) && t.getPaperId().equals(v.getPaperId()));
                if(pub.isEmpty()){unavailable++;continue;}
                try{
                    var paper=ExamMarking.decode(pub.get().snapshot(),new com.fasterxml.jackson.core.type.TypeReference<ExamMarking.Paper>(){});
                    if(!t.getPaperId().equals(paper.id()) || paper.revision()!=pub.get().getRevision() || paper.questions()==null){unavailable++;continue;}
                    for(var item:paper.questions())if(item.stem()!=null)used.add(item.stem());
                }catch(com.smartcourse.backend.common.BusinessException e){unavailable++;}
            }
            return Map.of("unavailable",unavailable,"stems",page(List.copyOf(used),p));
        }
        boolean personal=q.view().equals("student");
        check(personal || q.view().equals("class"),"请选择学情类型");
        if(personal){
            check(q.studentId()!=null,"请选择学生");
            ws.access.studentIn(cid,q.studentId());
        }else check(q.studentId()==null,"班级查询不能指定学生");
        var sid=q.studentId();
        var facts=mastery.facts(room,sid,q.nodeId(),q.taskId());
        out.put("scope","已公布计分考试，rate 为得分率百分比，多标签同题不能分别归因。作业和课堂另列，均为全班级历史，taskId 只筛选考试。");
        out.put("enrolled",facts.enrolled());out.put("omitted",facts.omitted());
        out.put("examTopics",page(facts.metrics().stream().sorted(Comparator.comparing(m->m.stats().rate(),Comparator.nullsLast(Comparator.naturalOrder()))).toList(),p));
        out.put("questions",page(facts.questions(),p));
        if(personal)out.put("answers",page(facts.answers(),p));
        var roster=mastery.learners(cid).stream().map(s->s.id()).collect(Collectors.toSet());
        var official=GradeSource.official(personal?grades.findByClassIdAndStudentId(cid,sid):grades.findByClassId(cid),visible,cid)
            .stream().filter(g->roster.contains(g.getStudentId()) && GradeSource.valid(g) && (g.getOutcome()==null || "SCORED".equals(g.getOutcome()))).toList();
        var work=new ArrayList<Object>();
        for(var task:visible){
            var nodes=KnowledgeBindingService.parse(task.getKnowledgeNodeIdsJson());
            if(!"EXAM".equals(task.getTaskType()) && !"HOMEWORK".equals(task.getTaskType()))continue;
            if(q.nodeId()!=null && "HOMEWORK".equals(task.getTaskType()) && !nodes.contains(q.nodeId()))continue;
            var row=new LinkedHashMap<String,Object>();
            row.put("taskId",task.getId());row.put("title",task.getTaskTitle());row.put("type",task.getTaskType());
            row.put("start",task.getStartAt());row.put("nodes",nodes);
            var marks=official.stream().filter(g->task.getId().equals(g.getTaskId())).toList();
            row.put("graded",marks.size());
            if(!marks.isEmpty()){
                row.put("score",marks.stream().map(GradeItem::getScore).reduce(BigDecimal.ZERO,BigDecimal::add));
                row.put("full",marks.stream().map(GradeItem::getTotalScore).reduce(BigDecimal.ZERO,BigDecimal::add));
            }
            if("HOMEWORK".equals(task.getTaskType())){
                var entries=submissions.findByTaskIdAndDeletedFalse(task.getId()).stream()
                    .filter(s->s.getSubmitAt()!=null && roster.contains(s.getStudentId()) && (!personal || sid.equals(s.getStudentId()))).toList();
                row.put("submitted",entries.size());
                if(personal)row.put("responses",entries.stream().map(s->Objects.toString(s.getSubmitText(),"")).toList());
            }
            work.add(row);
        }
        out.put("tasks",page(work,p));
        out.put("classroom",page(checks.classReports(teacher,cid).stream()
            .filter(r->q.nodeId()==null || q.nodeId().equals(r.preview().nodeId()))
            .map(r->Map.of("opened",r.opened(),"topic",r.preview().node(),"nodeId",r.preview().nodeId(),
                "enrolled",r.enrolled(),"first",r.first(),"support",r.support(),"retest",r.retest(),
                "recovered",r.recovered(),"missedAgain",r.missedAgain())).toList(),p));
        return out;
    }
    @org.springframework.beans.factory.annotation.Autowired private ExamPublicationRepository publications;
}
