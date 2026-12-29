package com.smartcourse.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.repository.*;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Teacher-only, class-scoped aggregates. Never copy student text, answers or AI conversations. */
@RestController
@RequestMapping("/api/teacher/teaching")
@Transactional(readOnly=true)
public class ClassEvidence {
    private final ClassAccess access;
    private final LearningTaskRepository tasks;
    private final ExamPublicationRepository papers;
    private final GradingResults grades;
    private final TeachingScope scope;

    ClassEvidence(ClassAccess access, LearningTaskRepository tasks, ExamPublicationRepository papers,
                  GradingResults grades, TeachingScope scope){
        this.access=access; this.tasks=tasks; this.papers=papers; this.grades=grades; this.scope=scope;
    }
    public record Homework(long taskId,String title,Map<Long,Map<String,java.math.BigDecimal>> nodes){}
    public record Evidence(List<Homework> homework,Set<Long> usedIds,Set<String> usedStems,int unavailable){}
    @GetMapping("/evidence")
    public ApiResponse<Evidence> evidence(@RequestParam Long classId){
        access.manage(classId);
        var work=new ArrayList<Homework>();
        var exams=new LinkedHashMap<Long,Long>();
        var ids=new TreeSet<Long>();
        var stems=new TreeSet<String>();
        for(var t:tasks.findByClassIdAndDeletedFalse(classId)){
            if(!scope.visible(t)||"DRAFT".equals(t.getStatus()))continue;
            if("EXAM".equals(t.getTaskType())&&t.getPaperId()!=null)exams.put(t.getId(),t.getPaperId());
            if("HOMEWORK".equals(t.getTaskType())){
                var nodes=grades.coverage(t.getId());
                if(!nodes.isEmpty())work.add(new Homework(t.getId(),t.getTaskTitle(),nodes));
            }
        }
        int available=0;
        for(var row:papers.findAllById(exams.keySet())){
            if(!classId.equals(row.getClassId())||!Objects.equals(exams.get(row.getTaskId()),row.getPaperId()))continue;
            try{
                var paper=ExamMarking.decode(row.snapshot(),new TypeReference<ExamMarking.Paper>(){});
                if(!row.getPaperId().equals(paper.id())||paper.revision()!=row.getRevision()||paper.questions()==null
                    ||paper.questions().size()!=row.getQuestionCount()||paper.questions().stream().anyMatch(q->q==null||q.id()==null||q.stem()==null))continue;
                for(var q:paper.questions()){
                    ids.add(q.id());
                    stems.add(q.stem().strip().replaceAll("(?U)\\s+"," "));
                }
                available++;
            }catch(com.smartcourse.backend.common.BusinessException ignored){ /* Unreadable history is reported below. */ }
        }
        return ApiResponse.success(new Evidence(work,ids,stems,exams.size()-available));
    }
}
