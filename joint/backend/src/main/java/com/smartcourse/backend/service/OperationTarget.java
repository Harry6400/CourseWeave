package com.smartcourse.backend.service;

import com.smartcourse.backend.entity.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Component;
import java.util.*;

/** Include the existing object in the teacher's decision, and reject stale requests. */
@Component
class OperationTarget {
    private final EntityManager db;
    OperationTarget(EntityManager db){this.db=db;}
    String describe(String action,Map<String,Object> args,long teacher,boolean lock){
        String key;
        Class<?> type;
        switch(action){
            case "question.edit","question.delete" -> {key="questionId";type=Question.class;}
            case "task.edit","task.update","task.delete","task.release","task.missing" -> {key="taskId";type=LearningTask.class;}
            case "task.grade" -> {key="submissionId";type=TaskSubmission.class;}
            case "exam.grade" -> {key="attemptId";type=ExamAttempt.class;}
            case "paper.edit","paper.delete","paper.publish" -> {key=action.equals("paper.publish")?"paperId":"id";type=ExamPaper.class;}
            case "graph.edit","graph.move","graph.delete" -> {key="nodeId";type=KnowledgeNode.class;}
            case "resource.edit","resource.delete" -> {key="resourceId";type=CourseResource.class;}
            case "video.edit","video.delete" -> {key="videoId";type=CourseVideo.class;}
            case "class.edit","class.archive","class.delete","class.add","class.remove","class.enroll" -> {key="classId";type=TeachingClass.class;}
            default -> {return "";}
        }
        long id;
        try{id=Long.parseLong(String.valueOf(args.get(key)));}
        catch(NumberFormatException e){throw ClassAccess.denied();}
        var row=db.find(type,id,lock?LockModeType.PESSIMISTIC_WRITE:LockModeType.NONE);
        if(row==null||row instanceof BaseEntity b && b.getDeleted())throw ClassAccess.denied();
        String title;
        if(row instanceof Question q && Objects.equals(teacher,q.getCreatedBy()))title=q.getStem();
        else if(row instanceof ExamPaper p && Objects.equals(teacher,p.getCreatedBy()))title=p.getPaperTitle()+" · "+p.getStatus();
        else if(row instanceof LearningTask t && owns(t.getClassId(),teacher))title=t.getTaskTitle()+" · "+t.getStatus()+" · 班级 #"+t.getClassId();
        else if(row instanceof KnowledgeNode n)title=n.getNodeName()+" · "+n.getStatus();
        else if(row instanceof TeachingClass c && Objects.equals(teacher,c.getTeacherId()))title=c.getClassName();
        else if(row instanceof CourseResource r && Objects.equals(teacher,r.getUploaderId()))title=r.getResourceTitle();
        else if(row instanceof CourseVideo v && owns(v.getClassId(),teacher))title=v.getTitle();
        else if(row instanceof TaskSubmission s)title=grade(teacher,s.getTaskId(),s.getStudentId(),s.getScore());
        else if(row instanceof ExamAttempt s)title=grade(teacher,s.getTaskId(),s.getStudentId(),s.getTotalScore());
        else throw ClassAccess.denied();
        return "#"+id+" · "+title+" · "+(row instanceof BaseEntity b?b.getUpdatedAt():((ExamAttempt)row).getSaveRevision());
    }
    private boolean owns(Long id,long teacher){
        var c=db.find(TeachingClass.class,id);
        return c!=null&&Objects.equals(teacher,c.getTeacherId())&&!c.getDeleted();
    }
    private String grade(long teacher,long tid,long sid,Object score){
        var t=db.find(LearningTask.class,tid);
        if(t==null||!owns(t.getClassId(),teacher))throw ClassAccess.denied();
        return t.getTaskTitle()+" · 学生 #"+sid+" · 原分数 "+Objects.toString(score,"未评分");
    }
}
