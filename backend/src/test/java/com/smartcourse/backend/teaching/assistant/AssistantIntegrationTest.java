package com.smartcourse.backend.teaching.assistant;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.RegisteredTeacherTest;
import com.smartcourse.backend.teaching.dto.AssistantRequests.*;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "spring.datasource.url=jdbc:h2:mem:assistant;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop", "file.upload-dir=target/assistant-uploads",
        "ai.provider=disabled", "smart-course.mail.enabled=false"
})
class AssistantIntegrationTest extends RegisteredTeacherTest {
    @org.springframework.beans.factory.annotation.Value("${local.server.port}") int port;
    @Autowired AssistantService drafts;
    @Autowired HandoffService handoff;
    @Autowired TeachingClassRepository classes;
    @Autowired GraphCommands graph;
    @Autowired JdbcTemplate jdbc;
    long course, second, other, node, foreign;
    String stranger, agent;
    AssistantService.IssuedGrant grant;

    private long room(String title, String name) {
        var row=new TeachingClass();
        row.setTeacherId(teacherId);
        row.setClassName(name);
        row.setSemester("秋季");
        row.setStatus("OPEN");
        row.setCourseInfoJson("{\"courseName\":\""+title+"\"}");
        return classes.saveAndFlush(row).getId();
    }
    private long point(long id,String name,long version) {
        return graph.createNode(teacherAuth,new CreateKnowledgeNodeRequest(id,null,name,"N"+version,
                "仅教师核对的说明","基础",null,null),version).getId();
    }
    @BeforeEach void before() {
        course=room("Python","01 班");
        second=room("Python","02 班");
        other=room("算法","03 班");
        node=point(course,"左连接",0);
        foreign=point(other,"排序",0);
        stranger="Bearer user-"+anotherTeacher();
        grant=drafts.issue(teacherAuth,course,new GrantRequest("合成数据测试",1,true));
        agent="Bearer "+grant.token();
    }
    private void rejects(int code, Runnable work) {
        assertThatThrownBy(work::run).isInstanceOfSatisfying(BusinessException.class,
                ex->assertThat(ex.getCode()).isEqualTo(code));
    }
    private Proposal task(String type,long c,long... ids) {
        return new Proposal("TASK","两种三行",c,1L,"先写下会出现哪些行",type,
                Arrays.stream(ids).boxed().toList(),null,null,"可查文档，先独立作答","换订单情境",null,null,false);
    }
    private Proposal memo(String detail,boolean share,String day) {
        return new Proposal("MEMO","下次课",second,1L,detail,null,null,null,null,null,null,null,day,share);
    }
    private Proposal course(String source,String body,String role) {
        return new Proposal("COURSE","合并章",second,1L,"按大纲复核",null,null,null,
                List.of(new SourceLine(source,"第3页",role,body,"b".repeat(64))),null,null,null,null,false);
    }
    private QuestionDraft question(String answer,boolean selected,String note) {
        return new QuestionDraft("SINGLE","有几行？",List.of("三","四"),answer,"先逐行配对",
                BigDecimal.TEN,List.of(node),"例题.docx · 段2",selected,note,3);
    }
    private Proposal paper(QuestionDraft... items) {
        return new Proposal("PAPER","课堂核对",second,1L,null,null,null,List.of(items),
                null,"独立作答","解释并验证",20,null,false);
    }
    private long create(Proposal p) {
        return drafts.agentCreate(agent,new CreateDraft(UUID.randomUUID().toString(),p)).id();
    }
    private AssistantService.DraftHeader review(long id,long rev,String action,Proposal p) {
        return drafts.review(teacherAuth,course,id,new ReviewDraft(rev,action,p,"课堂核实"));
    }
    @Test void leastPrivilegeRevocationRedactionAndExpiry() {
        var ctx=drafts.context(agent);
        assertThat(ctx).containsEntry("courseId",course).containsEntry("graphVersion",1L)
                .containsEntry("canDraft",true).doesNotContainKeys("roster","teacherId","teacherAuth","answers","drafts");
        assertThat(ctx.toString()).contains("01 班","02 班","左连接").doesNotContain("03 班","排序","仅教师核对");
        assertThat(drafts.grants(teacherAuth,course).toString()).doesNotContain(grant.token());
        assertThat(jdbc.queryForObject("select fingerprint from teaching_assistant_grant where id=?",String.class,
                grant.grant().id())).hasSize(64).isNotEqualTo(grant.token());
        var req=new CreateDraft("case-0001",task("HOMEWORK",second,node));
        var id=drafts.agentCreate(agent,req).id();
        String read="Bearer "+drafts.issue(teacherAuth,course,new GrantRequest("对照",24,false)).token();
        assertThat(drafts.context(read)).containsEntry("canDraft",false);
        rejects(403,()->drafts.agentCreate(read,req));
        rejects(404,()->drafts.status(read,id));
        rejects(401,()->drafts.detail(agent,course,id));
        rejects(401,()->drafts.review(agent,course,id,new ReviewDraft(1L,"APPROVE",req.proposal(),null)));
        rejects(401,()->drafts.context(teacherAuth));
        rejects(403,()->drafts.list(stranger,course,null));
        rejects(404,()->drafts.detail(teacherAuth,other,id));
        rejects(403,()->drafts.revoke(stranger,course,grant.grant().id()));
        rejects(400,()->drafts.issue(teacherAuth,course,new GrantRequest("bad",2,true)));
        drafts.revoke(teacherAuth,course,grant.grant().id());
        rejects(401,()->drafts.context(agent));
        rejects(401,()->drafts.agentCreate(agent,req));
        rejects(401,()->drafts.status(agent,id));
        jdbc.update("update teaching_assistant_grant set expires_at='2020-01-01' where course_id=?",course);
        rejects(401,()->drafts.context(read));
    }
    private com.fasterxml.jackson.databind.JsonNode send(String path,String auth,String data) throws Exception {
        var uri=java.net.URI.create("http://127.0.0.1:"+port+"/api/knowledge/v1/assistant"+path);
        var request=java.net.http.HttpRequest.newBuilder(uri)
                .header("Authorization",auth).header("Content-Type","application/json")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(data)).build();
        var response=java.net.http.HttpClient.newBuilder().version(java.net.http.HttpClient.Version.HTTP_1_1)
                .build().send(request,java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.body());
    }
    @Test void httpOmittedBooleansDefaultToNoPermissionAndNoSelection() throws Exception {
        var result=send("/grants?courseId="+course,teacherAuth,"{\"label\":\"备课\",\"hours\":1}");
        assertThat(result.path("code").asInt()).isEqualTo(200);
        assertThat(result.at("/data/grant/drafts").asBoolean(true)).isFalse();
        String input="""
                {"requestId":"web-round-01","proposal":{"kind":"PAPER","title":"入门","classId":%d,
                "graphVersion":1,"minutes":10,"questions":[{"type":"SHORT","stem":"怎样配对？"}]}}
                """.formatted(second);
        var created=send("/agent/drafts",agent,input);
        assertThat(created.path("code").asInt()).isEqualTo(200);
        var p=drafts.detail(teacherAuth,course,created.at("/data/id").asLong()).proposal();
        assertThat(p.share()).isFalse();
        assertThat(p.questions().get(0).selected()).isFalse();
        assertThat(send("/agent/drafts",agent,input.replace("10,","null,")).path("code").asInt()).isEqualTo(400);
        assertThat(send("/agent/drafts",agent,"{").path("code").asInt()).isEqualTo(400);
    }
    @Test void timeAndOriginAreCheckedAgainOnTheServer() {
        var q=question("A",true,"");
        var slow=new QuestionDraft(q.type(),q.stem(),q.options(),q.answer(),q.analysis(),q.points(),
                q.knowledgeNodeIds(),q.source(),true,"",21);
        var p=paper(slow);
        long id=create(p);
        rejects(400,()->review(id,1,"APPROVE",p));
        rejects(400,()->create(course("前言\n讲义.md","正文","LESSON")));
        rejects(400,()->create(course("D：＼课件.pdf","正文","LESSON")));
        rejects(400,()->create(paper(new QuestionDraft(q.type(),q.stem(),q.options(),q.answer(),q.analysis(),
                q.points(),q.knowledgeNodeIds(),"来源：/private/试题.docx",true,"",1))));
        review(id,1,"APPROVE",paper(q));
    }
    @Test void fiveKindsRequireActiveSameCourseConfirmedPointsAndAreNeverPublished() {
        int total=0;
        for (String type:List.of("HOMEWORK","READING","VIDEO","CHECKIN","EXAM")) {
            rejects(400,()->create(task(type,second)));
            rejects(400,()->create(task(type,second,foreign)));
            rejects(403,()->create(task(type,other,node)));
            var p=task(type,second,node,node);
            var id=create(p);
            rejects(409,()->handoff.export(teacherAuth,course,id,1L,false));
            var adopted=review(id,1,"APPROVE",p);
            assertThat(adopted.referenceId()).isNotNull();
            var packet=(HandoffService.TeachingPacket)handoff.export(teacherAuth,course,id,2L,false);
            assertThat(packet.knowledgeNodeIds()).containsExactly(node);
            assertThat(packet.taskType()).isEqualTo(type);
            assertThat(packet.classId()).isEqualTo(second);
            assertThat(packet.published()).isFalse();
            assertThat(drafts.status(agent,id).state()).isEqualTo("APPROVED");
            ++total;
        }
        assertThat(drafts.list(teacherAuth,course,null)).hasSize(total);
        var top=drafts.list(teacherAuth,course,null).get(0);
        assertThat(drafts.list(teacherAuth,course,top.id())).hasSize(total-1);
        var room=classes.findById(second).orElseThrow();
        room.setStatus("CLOSED");
        classes.saveAndFlush(room);
        rejects(409,()->handoff.export(teacherAuth,course,top.id(),2L,false));
        rejects(409,()->create(task("EXAM",second,node)));
    }
    @Test void concurrentRetryOneRecordAndNoSilentOverwrite() throws Exception {
        var p=task("HOMEWORK",second,node);
        var req=new CreateDraft("client.2026-12.1234",p);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var go=new CountDownLatch(1);
            Callable<AssistantService.Receipt> job=()->{go.await();return drafts.agentCreate(agent,req);};
            var a=pool.submit(job);
            var b=pool.submit(job);
            go.countDown();
            var x=a.get(10,TimeUnit.SECONDS);
            var y=b.get(10,TimeUnit.SECONDS);
            assertThat(x.id()).isEqualTo(y.id());
            assertThat(x.replayed()).isNotEqualTo(y.replayed());
            assertThat(drafts.list(teacherAuth,course,null)).hasSize(1);
            rejects(409,()->drafts.agentCreate(agent,new CreateDraft(req.requestId(),task("VIDEO",second,node))));
            review(x.id(),1,"SAVE",p);
            rejects(409,()->review(x.id(),1,"APPROVE",p));
            rejects(400,()->review(x.id(),2,"APPROVE",task("EXAM",course,node)));
            var head=review(x.id(),2,"APPROVE",p);
            assertThat(drafts.agentCreate(agent,req).state()).isEqualTo("APPROVED");
            assertThat(drafts.detail(teacherAuth,course,x.id()).history()).hasSize(3);
            rejects(409,()->review(x.id(),3,"SAVE",p));
            rejects(401,()->handoff.export(agent,course,x.id(),head.revision(),false));
            review(x.id(),3,"REOPEN",null);
            rejects(409,()->handoff.export(teacherAuth,course,x.id(),head.revision(),false));
        } finally { pool.shutdownNow(); }
    }
    @Test void onlyTeacherChosenAndCorrectedQuestionsAppearInHandoff() {
        var a=question("B",true,"");
        var b=question("A",true,"");
        var p=paper(a,b);
        var id=create(p);
        rejects(400,()->review(id,1,"APPROVE",p));
        rejects(400,()->review(id,1,"APPROVE",paper(question("D",true,""))));
        rejects(400,()->review(id,1,"APPROVE",paper(question("A",true,"缺图片"))));
        rejects(400,()->review(id,1,"APPROVE",paper(question("A",false,""))));
        review(id,1,"APPROVE",paper(a,question("A",false,"旧答案待核")));
        var packet=(HandoffService.TeachingPacket)handoff.export(teacherAuth,course,id,2L,false);
        assertThat(packet.questions()).hasSize(1);
        assertThat(packet.questions().get(0).answer()).isEqualTo("B");
        var limited=(HandoffService.LearningBrief)handoff.export(teacherAuth,course,id,2L,true);
        assertThat(limited.learningGoals()).containsExactly("左连接");
        assertThat(AssistantService.write(limited)).doesNotContain("questions","answer","例题.docx","先逐行配对","有几行");
        assertThat(drafts.context(agent).toString()).doesNotContain("例题.docx","有几行");
        point(course,"连接键",1);
        rejects(409,()->handoff.export(teacherAuth,course,id,2L,false));
        rejects(409,()->create(p));
    }
    @Test void permissionToShareIsAnExplicitRevocableTeacherDecision() {
        var p=memo("先画配对",false,null);
        var shared=memo("先画配对",true,LocalDate.now().plusDays(1).toString());
        rejects(403,()->create(shared));
        long id=create(p);
        assertThat(drafts.context(agent).toString()).doesNotContain("先画配对");
        rejects(400,()->review(id,1,"APPROVE",memo("过期",true,"2020-01-01")));
        review(id,1,"APPROVE",shared);
        assertThat(drafts.context(agent).toString()).contains("先画配对");
        rejects(404,()->drafts.approved(teacherAuth,course,id,2));
        review(id,2,"ARCHIVE",null);
        assertThat(drafts.context(agent).toString()).doesNotContain("先画配对");
        review(id,3,"FORGET",null);
        rejects(404,()->drafts.detail(teacherAuth,course,id));
        assertThat(drafts.list(teacherAuth,course,null)).isEmpty();
        assertThat(jdbc.queryForObject("select content from teaching_proposal where id=?",String.class,id)).isNull();
    }
    @Test void newApprovalNeverOverwritesItsPredecessor() {
        var original=task("READING",second,node);
        long id=create(original);
        var approved=review(id,1,"APPROVE",original);
        review(id,2,"REOPEN",null);
        review(id,3,"APPROVE",task("VIDEO",second,node));
        var old=drafts.approved(teacherAuth,course,id,2);
        assertThat(old.referenceId()).isEqualTo(approved.referenceId());
        assertThat(old.proposal().taskType()).isEqualTo("READING");
        assertThat(drafts.approved(teacherAuth,course,id,4).proposal().taskType()).isEqualTo("VIDEO");
        rejects(404,()->drafts.approved(teacherAuth,course,id,3));
        rejects(401,()->drafts.approved(agent,course,id,2));
        rejects(403,()->drafts.approved(stranger,course,id,2));
        rejects(409,()->handoff.export(teacherAuth,course,id,2L,false));
    }

    @Test void courseExcerptsStayPrivateAndRejectUnsafeInput() {
        rejects(400,()->create(course("/private/讲义.md","正文","LESSON")));
        rejects(400,()->create(course("讲义.md","学号：100000","LESSON")));
        rejects(400,()->create(course("讲义.md","a@example.com","LESSON")));
        rejects(400,()->create(course("讲义.md","正文","INVALID")));
        var p=course("实验.md","比较两种连接方式","EXERCISE");
        var id=drafts.webCreate(teacherAuth,course,new CreateDraft("web-local-01",p)).id();
        rejects(404,()->drafts.status(agent,id));
        rejects(400,()->review(id,1,"APPROVE",course("实验.md","暂不讲","DEFERRED")));
        review(id,1,"APPROVE",p);
        assertThat(drafts.context(agent).toString()).doesNotContain("实验.md","比较两种连接方式");
        rejects(409,()->handoff.export(teacherAuth,course,id,2L,false));
        rejects(400,()->review(id,2,"FORGET",null));
    }
    private Outcome result(long ref,long room,long topic,String task,String stage,int right) {
        return new Outcome(course,room,1L,ref,2L,task,"v1","lesson-1",topic,stage,
                40,35,33,right,3,5,"逐一复核重复匹配");
    }
    @Test void rejectWrongReceiptAndSeparateConditionalEvidenceFromIndependentRetest() {
        var p=task("HOMEWORK",second,node);
        var id=create(p);
        var ref=review(id,1,"APPROVE",p).referenceId();
        var observed=result(ref,second,node,"t-1","OBSERVED",24);
        rejects(409,()->handoff.receive(teacherAuth,course,id,result(ref,course,node,"t-1","OBSERVED",24)));
        rejects(409,()->handoff.receive(teacherAuth,course,id,result(ref+1,second,node,"t-1","OBSERVED",24)));
        rejects(422,()->handoff.receive(teacherAuth,course,id,result(ref,second,foreign,"t-1","OBSERVED",24)));
        rejects(400,()->handoff.receive(teacherAuth,course,id,result(ref,second,node,"t-1","OBSERVED",30)));
        var r=handoff.receive(teacherAuth,course,id,observed);
        assertThat(r.unanswered()).isEqualTo(5);
        assertThat(r.undecided()).isEqualTo(2);
        assertThat(r.other()).isOne();
        assertThat(r.suggestion()).contains("重复退款");
        assertThat(handoff.receive(teacherAuth,course,id,observed).id()).isEqualTo(r.id());
        rejects(409,()->handoff.receive(teacherAuth,course,id,result(ref,second,node,"t-2","OBSERVED",24)));
        rejects(409,()->handoff.receive(teacherAuth,course,id,result(ref,second,node,"t-1","OBSERVED",20)));
        var another=create(p);
        long next=review(another,1,"APPROVE",p).referenceId();
        rejects(409,()->handoff.receive(teacherAuth,course,another,result(next,second,node,"t-1","OBSERVED",24)));
        point(course,"新的图谱",1);
        assertThat(drafts.detail(teacherAuth,course,id).referencedNodes())
                .containsExactly(new AssistantService.ReferencedNode(node,"左连接"));
        handoff.receive(teacherAuth,course,id,result(ref,second,node,"t-1","INDEPENDENT",25));
        assertThat(handoff.observations(teacherAuth,course,id)).hasSize(2);
        rejects(409,()->review(id,2,"REOPEN",null));
        review(id,2,"ARCHIVE",null);
        assertThat(handoff.observations(teacherAuth,course,id)).hasSize(2);
        rejects(401,()->handoff.observations(agent,course,id));
    }
}
