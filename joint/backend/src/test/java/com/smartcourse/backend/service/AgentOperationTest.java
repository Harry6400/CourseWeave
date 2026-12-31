package com.smartcourse.backend.service;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.*;
import com.smartcourse.backend.repository.*;
import com.smartcourse.backend.dto.AssistantRequests.GrantRequest;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import static com.smartcourse.backend.service.AgentOperationController.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AgentOperationTest {
    @Autowired PreparationController keys;
    @Autowired AgentOperationController api;
    @Autowired TeacherOperations ops;
    @Autowired TeachingWorkspace ws;
    @Autowired UserRepository users;
    @Autowired LearningTaskRepository tasks;
    String auth;
    long id,cid,teacher;
    @BeforeEach void setup(){
        var u=new User();u.setUsername("opteacher");u.setPasswordHash("unused");u.setRealName("操作验证");u.setStatus("ENABLED");u.setUserType("TEACHER");
        teacher=users.save(u).getId();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(teacher,null,List.of(new SimpleGrantedAuthority("ROLE_TEACHER"))));
        var c=new TeachingClass();c.setTeacherId(teacher);c.setCourseId(ws.course.courseId());c.setClassName("操作班");c.setStatus("OPEN");c.setSemester("春季");c.setCourseInfoJson("{}");
        cid=ws.classes.save(c).getId();
        var grant=(Map<?,?>)keys.connect(new GrantRequest("验证",1,false,true,2,List.of())).getData();
        auth="Bearer "+grant.get("token");id=(Long)grant.get("id");
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    Map<?,?> call(String name,String request,Map<String,Object> args){
        return (Map<?,?>)api.call(auth,new Call(name,request,args,null)).getData();
    }
    @Test void scopeAndModes(){
        assertTrue(((List<?>)api.call(auth,new Call("catalog",null,null,null)).getData()).isEmpty());
        assertThrows(BusinessException.class,()->api.policy(id,new Policy(Map.of("grade.correct","write"),true,0)));
        assertThrows(BusinessException.class,()->api.policy(id,new Policy(Map.of("task.delete","write"),true,0)));
        assertThrows(BusinessException.class,()->api.policy(id,new Policy(Map.of("student.get","read"),true,0)));
        assertThrows(BusinessException.class,()->call("task.create","12345678",Map.of()));
        assertThrows(BusinessException.class,()->call("grants","12345678",Map.of()));
    }
    @Test void protectedFields(){
        for(var e:ops.entries.values()){
            if(e.spec().name().matches(".*[.](delete|publish|grade|correct|release|send|remove|archive|cancel)"))
                assertEquals("confirm",e.spec().mode(),e.spec().name());
        }
        for(String action:List.of("graph.add","task.create","paper.create")){
            var entry=ops.entries.get(action);
            assertThrows(BusinessException.class,()->ops.normalize(entry,Map.of("body",Map.of("status","PUBLISHED"))));
            assertEquals("DRAFT",((Map<?,?>)ops.normalize(entry,Map.of("body",Map.of())).get("body")).get("status"));
        }
        var draft=ops.entries.get("grading.draft");
        assertThrows(BusinessException.class,()->ops.normalize(draft,Map.of("body",Map.of("share",1))));
        assertEquals(false,((Map<?,?>)ops.normalize(draft,Map.of("body",Map.of())).get("body")).get("share"));
        assertThrows(BusinessException.class,()->ops.normalize(ops.entries.get("student.create"),Map.of("body",Map.of("school","学院","password","invalid"))));
    }
    @Test void taskDraft(){
        api.policy(id,new Policy(Map.of("task.create","write","task.edit","write"),true,0));
        var row=call("task.create","draft001",Map.of("body",Map.of("classId",cid,"taskType","HOMEWORK","taskTitle","练习","submitMethod","TEXT","totalScore",10,"scoreComponent","作业")));
        var task=(LearningTask)row.get("result");
        assertEquals("DRAFT",tasks.findById(task.getId()).orElseThrow().getStatus());
        assertEquals(teacher,task.getCreatorId());
        call("task.edit","edit0001",Map.of("taskId",task.getId(),"body",Map.of("taskTitle","更新练习")));
        assertEquals("更新练习",tasks.findById(task.getId()).orElseThrow().getTaskTitle());
        assertEquals("DRAFT",task.getStatus());
        assertThrows(BusinessException.class,()->call("task.create","draft002",Map.of("body",Map.of("status","PUBLISHED"))));
    }
    @Test void approvalOnce(){
        api.policy(id,new Policy(Map.of("lesson.create","write","lesson.cancel","confirm"),true,0));
        Map<String,Object> args=Map.of("body",Map.of("classId",cid,"title","函数","start","2027-01-01T10:00:00","end","2027-01-01T11:00:00"));
        var key=call("lesson.create","lesson01",args).get("result");
        assertEquals("DONE",call("lesson.create","lesson01",args).get("state"));
        assertEquals(1,ws.mine(teacher,"LESSON").size());
        for(boolean approve:List.of(false,true)){
            var result=call("lesson.cancel","cancel00"+approve,Map.of("key",key,"revision",1));
            assertEquals("PENDING",result.get("state"));
            assertEquals(1,ws.mine(teacher,"LESSON").size());
            var pending=(Map<?,?>)((List<?>)api.pending().getData()).get(0);
            var decision=new Decision(approve,(String)((Map<?,?>)pending.get("request")).get("fingerprint"));
            api.decide((long)result.get("id"),decision);
            assertEquals(approve?0:1,ws.mine(teacher,"LESSON").size());
            assertEquals(approve?"APPROVED":"REJECTED",call("receipt","cancel00"+approve,Map.of()).get("state"));
        }
    }
    @Test void permissionChangeInvalidates(){
        api.policy(id,new Policy(Map.of("lesson.cancel","confirm"),true,0));
        call("lesson.cancel","cancel01",Map.of("key","missing","revision",1));
        api.policy(id,new Policy(Map.of(),false,1));
        assertEquals("EXPIRED",call("receipt","cancel01",Map.of()).get("state"));
        assertTrue(((List<?>)api.pending().getData()).isEmpty());
    }
}
