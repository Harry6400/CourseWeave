package com.smartcourse.backend.teaching;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "spring.datasource.url=jdbc:h2:mem:studio_api;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "ai.provider=disabled", "smart-course.mail.enabled=false", "teaching.material-private-dir=target/teaching-http-originals",
        "file.upload-dir=target/teaching-http-uploads","spring.jpa.hibernate.ddl-auto=create-drop"
})
class TeachingStudioHttpTest {
    @Value("${local.server.port}") int port;
    @Autowired TeachingClassRepository classes;
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final ObjectMapper json = new ObjectMapper();
    @Autowired UserRepository users;
    private long teacherId;

    private long createTeacher(String username) {
        var teacher = new User();
        teacher.setUserType("TEACHER");
        teacher.setRealName("教学流程测试");
        teacher.setUsername(username);
        teacher.setStatus("ENABLED");
        teacher.setPasswordHash("unused");
        return users.saveAndFlush(teacher).getId();
    }

    private Long addClass(String name) {
        var row = new TeachingClass();
        row.setTeacherId(teacherId);
        row.setClassName(name);
        row.setCourseInfoJson("{\"courseName\":\"Python编程与数据分析基础\"}");
        row.setSemester("秋");
        row.setStatus("OPEN");
        return classes.saveAndFlush(row).getId();
    }

    private JsonNode send(String method,String path,String type,String body,int code) throws Exception {
        return sendAs(teacherId, method, path, type, body, code);
    }

    private JsonNode sendAs(long actor, String method, String path, String type, String body, int code) throws Exception {
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/"+path)).timeout(Duration.ofSeconds(10))
            .header("Authorization", "Bearer user-" + actor).header("Content-Type",type)
            .method(method,HttpRequest.BodyPublishers.ofString(body)).build();
        var response=client.send(request,HttpResponse.BodyHandlers.ofString());
        var envelope=json.readTree(response.body());
        assertThat(envelope.path("code").asInt()).as("%s %s",path,envelope.path("message")).isEqualTo(code);
        return envelope.path("data");
    }

    private long previewAndSelect(long course) throws Exception {
        String script = """
                import pandas as pd
                trips = pd.read_csv('trips.csv')
                alerts = pd.read_csv('alerts.csv')
                valid = alerts.dropna(subset=['line', 'day'])
                paired = trips.merge(valid, on=['line', 'day'])
                counts = paired.groupby('line').size()
                assert counts.sum() == len(paired)
                """.strip();
        String part = "--cw\r\nContent-Disposition: form-data; name=\"file\"; filename=\"sample.py\"\r\n"
                + "Content-Type: text/plain\r\n\r\n" + script + "\r\n--cw--\r\n";
        String field = "?courseId=" + course, type = "application/json";
        String url = "ai/knowledge-graph-draft/";
        var preview = send("POST", url + "local" + field, "multipart/form-data; boundary=cw", part, 200);
        assertThat(preview.at("/localReview/matchedUnits").asInt()).isEqualTo(7);
        assertThat(preview.at("/draft/nodes")).hasSize(6);
        assertThat(preview.at("/localReview/links/0/kind").asText()).isEqualTo("FLOW");
        if (Boolean.getBoolean("teaching.sample")) {
            var sample = json.createObjectNode();
            sample.set("draft", preview.get("draft"));
            sample.set("localReview", preview.get("localReview"));
            json.writerWithDefaultPrettyPrinter().writeValue(new java.io.File("target/local-preview-sample.json"), sample);
        }
        String query = "knowledge/graph" + field;
        assertThat(send("GET", query, type, "", 200).path("nodes")).isEmpty();
        String confirm = url + preview.get("id").asText() + "/confirm-selection" + field;
        String selection = "{\"nodeCodes\":[\"LOCAL-MULTI\"],\"edgeIndexes\":[]}";
        send("POST", confirm, type, selection, 200);
        send("POST", confirm, type, selection, 409);
        var graph = send("GET", query, type, "", 200);
        assertThat(graph.path("nodes")).hasSize(1);
        assertThat(graph.at("/nodes/0/nodeName").asText()).isEqualTo("多键连接");
        assertThat(graph.at("/nodes/0/sourceQuote").asText()).contains("merge");
        return graph.at("/nodes/0/id").asLong();
    }

    @Test
    void teachingWorkflowViaActualMultipartAndJsonRequests() throws Exception {
        teacherId = createTeacher("studio-http-teacher");
        Long course=addClass("旧班"), target=addClass("新班");
        var all=send("GET","classes?page=1&pageSize=10","application/json","",200);
        assertThat(all.path("records").size()).isEqualTo(2);
        assertThat(all.path("records").get(0).path("studentCount").asLong()).isZero();
        assertThat(all.path("records").get(0).path("courseInfo").path("courseKey").asText()).isNotBlank();
        long topic=previewAndSelect(course);
        String url="resources/v1/editions";
        StringBuilder body=new StringBuilder();
        Map.of("courseId",course.toString(),"resourceTitle","告警","resourceType","DOC","audience",target.toString())
                .forEach((k,v)->body.append("--cw\r\nContent-Disposition: form-data; name=\"").append(k).append("\"\r\n\r\n").append(v).append("\r\n"));
        body.append("--cw\r\nContent-Disposition: form-data; name=\"file\"; filename=\"sample.txt\"\r\nContent-Type: text/plain\r\n\r\nleft.merge(right)\r\n--cw--\r\n");
        var uploaded=send("POST",url,"multipart/form-data; boundary=cw",body.toString(),200);
        long resource=uploaded.get("id").asLong();
        assertThat(uploaded.path("hits").get(0).path("name").asText()).isEqualTo("多键连接");
        var records=send("GET","resources?classId="+course,"application/json","",200);
        assertThat(records.path("records").size()).isEqualTo(1);
        send("PUT","resources/"+resource,"application/json","{\"fileName\":\"unverified.csv\"}",409);
        String check=json.writeValueAsString(Map.of("version",uploaded.get("version").asLong(),"positions",List.of(0),"purpose","课堂示范"));
        String ct="application/json";
        var preview=send("GET","resources/"+resource+"/preview",ct,"",200);
        assertThat(preview.path("previewType").asText()).isEqualTo("UNSUPPORTED");
        var selected=send("POST",url+"/"+resource+"/confirm?courseId="+course,ct,check,200);
        assertThat(selected.path("confirmed").size()).isEqualTo(1);
        String usagePath="knowledge/v1/nodes/"+topic+"/usage?courseId="+course+"&graphVersion=1&classId=";
        assertThat(send("GET",usagePath+course,ct,"",200).path("materials")).isEmpty();
        var visibleUses=send("GET",usagePath+target,ct,"",200);
        assertThat(visibleUses.path("classId").asLong()).isEqualTo(target);
        assertThat(visibleUses.path("materials").get(0).path("id").asLong()).isEqualTo(resource);
        send("GET",usagePath+Long.MAX_VALUE,ct,"",403);
        send("GET",usagePath,ct,"",400);
        send("GET",usagePath+target+"&classId="+course,ct,"",400);
        send("GET",usagePath+"0",ct,"",400);
        var fullUsage=send("GET",usagePath.substring(0,usagePath.indexOf("&classId=")),ct,"",200);
        assertThat(fullUsage.path("materials")).hasSize(1);
        String path="classes/"+course+"/studio/v1/"+target;
        String evidenceQuery=json.writeValueAsString(Map.of("graphVersion",1,"knowledgeNodeIds",List.of(topic),"goal","选键"));
        var sources=send("POST",path+"/evidence-search",ct,evidenceQuery,200);
        assertThat(sources.get("matches")).hasSize(1);
        assertThat(sources.at("/matches/0/quote").asText()).isEqualTo("left.merge(right)");
        assertThat(sources.at("/matches/0/key").asText()).hasSize(64);
        assertThat(send("POST","classes/"+course+"/studio/v1/"+course+"/evidence-search",ct,evidenceQuery,200)
                .path("matches")).isEmpty();
        send("POST",path+"/evidence-search",ct,evidenceQuery.replace("\"graphVersion\":1","\"graphVersion\":0"),409);
        String design="""
            {"graphVersion":1,"knowledgeNodeIds":[%d],"resourceIds":[%d],"type":"HOMEWORK","title":"核对告警",
            "goal":"选择连接键","statement":"对比来源行","aiPolicy":"解释错误","probes":"为什么不能只看行数",
            "startAt":"2026-12-01T10:10:00","dueAt":"2026-12-02T10:10:00"}
            """.formatted(topic,resource).strip();
        String content="""
            {"revision":0,"content":{"draft":{%s,
              "plan":{"coverage":[{"goal":"旧目标","cells":["旧笔记","",""],"checked":false},
                      {"goal":"选择连接键","cells":["定位","解释","验证"],"checked":true,"private":"内部评语"}],
                      "oral":{"topic":"多键连接","seconds":90,"questions":["一","二","三","四","五"],"reason":"私下记录","outcome":"待核实"},
                      "transfer":{"algorithm":"双键内连接","scenes":["公交","门店"],"columns":["路线","日期","门店","批次"],
                      "level":0,"alias":"匿名甲","results":["","","","",""],"hints":["","","",""]}}},
              "observations":[{"id":"o1","task":"核对告警","topic":"多键连接","alias":"匿名甲","date":"2026-12-12",
                  "facts":"未检查空值","help":"AI 给出思路","levels":["已展示","需练习","需练习","待核实","待核实"]}],
              "practice":{"retests":[{"source":"o1","due":"2026-12-19","variant":"换场景","outcome":"待复测","evidence":"","date":""}],
                  "teams":[{"task":"合并","round":0,"members":["甲","乙","丙"],"notes":["","","","","","","","",""],"explanations":["","",""]}]},
              "research":{"active":"","previous":null,"samples":[],"history":[],"rulings":[],
                  "memos":[{"topic":"键","kind":"推迟","origin":"00:04:21","next":"补讲","done":false,"date":"2026-12-12"}]}}}
            """.formatted(design.substring(1,design.length()-1));
        send("POST",path+"/backup/validate",ct,content,200);
        send("POST",path+"/backup/validate",ct,content.replace("\"o1\",\"due\"","\"foreign\",\"due\""),400);
        send("POST",path+"/backup/validate",ct,content.replace("\"done\":false","\"done\":false,\"transcript\":\"private\""),400);
        send("PUT",path,ct,content.replace("\"checked\":true","\"checked\":1"),400);
        assertThat(send("GET",path,ct,"",200).path("revision").asLong()).isZero();
        var state=send("PUT",path,ct,content,200);
        assertThat(send("GET",path,ct,"",200).get("content")).isEqualTo(json.readTree(content).get("content"));
        send("POST","video-logs",ct,"{\"studentId\":999,\"resourceId\":"+resource+"}",403);
        var revision=state.get("revision").asLong();
        assertThat(revision).isPositive();
        String query=json.writeValueAsString(Map.of("task","核对告警","revision",revision,"knowledgeNodeId",topic));
        var report=send("POST",path+"/evidence",ct,query,200);
        assertThat(report.at("/all/people").asInt()).isEqualTo(1);
        assertThat(report.at("/withAiHelp/pending").asInt()).isEqualTo(1);
        assertThat(report.at("/dimensions/0/shown").asInt()).isEqualTo(1);
        assertThat(report.toString()).doesNotContain("匿名甲","内部评语","未检查空值","换场景","私下记录");
        send("POST",path+"/evidence",ct,query.replace("核对告警","其他任务"),409);
        send("POST",path+"/evidence",ct,json.writeValueAsString(Map.of("task","核对告警","revision",revision,"knowledgeNodeId",987654)),422);
        var result=send("POST",path+"/handoff",ct,"{\"revision\":"+revision+","+design.substring(1),200);
        assertThat(result.at("/plan/questions").size()).isEqualTo(5);
        assertThat(result.at("/plan/coverage/0/cells/1").asText()).isEqualTo("解释");
        assertThat(result.toString()).doesNotContain("旧笔记","旧目标","匿名甲","私下记录","内部评语","补讲","未检查空值","结果评语");
        send("POST",path+"/handoff",ct,"{\"revision\":"+revision+","+design.substring(1).replace("核对告警","被改动"),409);
        assertThat(result.path("referenceId").asLong()).isPositive();
        assertThat(result.path("classId").asLong()).isEqualTo(target);
        assertThat(result.path("resources").get(0).path("evidence").size()).isEqualTo(1);
        send("PUT",path,ct,"{\"revision\":0,\"content\":{}}",409);

        String insights = "knowledge/v1/insights?courseId=" + course + "&graphVersion=1&classId=";
        var metrics = send("GET", insights + target, ct, "", 200);
        assertThat(metrics.path("nodes")).hasSize(1);
        assertThat(metrics.at("/nodes/0/nodeId").asLong()).isEqualTo(topic);
        assertThat(metrics.at("/nodes/0/quotes").asInt()).isEqualTo(1);
        assertThat(metrics.at("/nodes/0/pending").asInt()).isEqualTo(1);
        assertThat(metrics.toString()).doesNotContain("匿名甲", "内部评语", "未检查空值");
        assertThat(send("GET", insights + course, ct, "", 200).path("nodes")).isEmpty();

        var archive = json.createObjectNode().put("revision", revision).put("mode", "KEEP");
        archive.set("content", json.readTree(content).get("content"));
        var receipt = send("POST", path + "/library", ct, archive.toString(), 200);
        long key = receipt.at("/summary/id").asLong();
        assertThat(key).isPositive();
        var saved = send("GET", path + "/library/" + key, ct, "", 200);
        assertThat(saved.at("/draft/title").asText()).isEqualTo("核对告警");
        assertThat(saved.toString()).doesNotContain("匿名甲","私下记录","内部评语","补讲","未检查空值","结果评语");
        assertThat(send("GET","classes/"+course+"/studio/v1/"+course+"/library",ct,"",200).path("items")).isEmpty();
    }

    private JsonNode upload(long course, long room, Long previous) throws Exception {
        var fields = new java.util.LinkedHashMap<>(Map.of("courseId", "" + course, "resourceTitle", "共同课件",
                "resourceType", "DOC", "audience", "" + room));
        if (previous != null) fields.put("previousId", previous.toString());
        var data = new StringBuilder();
        fields.forEach((k,v) -> data.append("--cc\r\nContent-Disposition: form-data; name=\"").append(k)
                .append("\"\r\n\r\n").append(v).append("\r\n"));
        data.append("--cc\r\nContent-Disposition: form-data; name=\"file\"; filename=\"sample.txt\"\r\n")
                .append("Content-Type: text/plain\r\n\r\nleft.merge(right)\r\n--cc--\r\n");
        return send("POST", "resources/v1/editions", "multipart/form-data; boundary=cc", data.toString(), 200);
    }

    @Test
    void classSourcesRemainCurrentUntilSaveArchiveAndHandoffEvenWithoutAnAttachment() throws Exception {
        teacherId = createTeacher("studio-citation-teacher");
        long course = addClass("一班"), room = addClass("二班"), topic = previewAndSelect(course);
        String ct = "application/json", path = "classes/" + course + "/studio/v1/" + room;
        var file = upload(course, room, null);
        long id = file.path("id").asLong();
        String check = json.writeValueAsString(Map.of("version", file.path("version").asLong(),
                "positions", List.of(0), "purpose", "核对"));
        String confirm = "resources/v1/editions/" + id + "/confirm?courseId=" + course;
        var edition = send("POST", confirm, ct, check, 200);
        var hit = edition.at("/confirmed/0");
        var proof = json.createObjectNode().put("resourceId",id).put("nodeId",topic)
                .put("fragmentNumber",hit.path("number").asInt()).put("revision",1)
                .put("version",edition.path("version").asLong()).put("quote",hit.path("quote").asText());
        var draft = json.createObjectNode().put("graphVersion",1).put("title","核对告警").put("goal","明确匹配键")
                .put("type","HOMEWORK").put("statement","找反例").put("aiPolicy","解释原理")
                .put("startAt","2026-12-01T10:10:00").put("dueAt","2026-12-02T10:10:00")
                .put("probes","教师手改\n【本地追问 · 多键连接】共同课件 · 第 1 版 · 第1页 · 资料 #" + id
                        + "\n引文 · " + proof.path("quote").asText() + "\n追问 · 怎么核对配对？");
        draft.putArray("resourceIds");
        draft.putArray("knowledgeNodeIds").add(topic);
        draft.putArray("citations").add(proof);
        var payload = json.createObjectNode().put("revision",0);
        var content = payload.putObject("content");
        content.set("draft",draft);

        var wrong = payload.deepCopy();
        ((ObjectNode)wrong.at("/content/draft/citations/0")).put("fragmentNumber",999);
        send("PUT",path,ct,wrong.toString(),409);
        ((ObjectNode)wrong.at("/content/draft/citations/0")).put("version","0");
        send("PUT",path,ct,wrong.toString(),400);
        send("PUT","classes/" + course + "/studio/v1/" + course,ct,payload.toString(),409);
        var edited = payload.deepCopy();
        ((ObjectNode)edited.at("/content/draft")).put("probes","我把原文改了");
        send("PUT",path,ct,edited.toString(),409);
        send("PUT",path,ct,payload.toString().replace("第 1 版","第 2 版"),409);
        send("PUT",path,ct,payload.toString().replace(" · 资料 #" + id," · 资料 #99" + id),409);
        assertThat(send("GET",path,ct,"",200).path("revision").asLong()).isZero();

        var saved = send("PUT",path,ct,payload.toString(),200);
        long revision = saved.path("revision").asLong();
        payload.put("revision",revision);
        var current = draft.deepCopy().put("revision",revision);
        current.remove("citations");
        var delivery = send("POST",path+"/handoff",ct,current.toString(),200);
        assertThat(delivery.path("design").has("citations")).isFalse();
        assertThat(delivery.path("resources")).isEmpty();
        var archived = send("POST",path+"/library",ct,payload.deepCopy().put("mode","KEEP").toString(),200);
        long libraryId = archived.at("/summary/id").asLong();
        assertThat(send("GET",path+"/library/"+libraryId,ct,"",200).at("/draft/citations/0")).isEqualTo(json.readTree(proof.toString()));
        String history = "/library/materials/" + id + "?version=" + proof.path("version").longValue();
        var used = send("GET",path+history,ct,"",200);
        assertThat(used.path("partial").asBoolean()).isFalse();
        assertThat(used.path("items")).hasSize(1);
        assertThat(used.at("/items/0/kind").asText()).isEqualTo("CITATION");
        assertThat(used.at("/items/0/title").asText()).isEqualTo("核对告警");
        assertThat(used.at("/items/0").size()).isEqualTo(3);
        assertThat(used.toString()).doesNotContain("教师手改","怎么核对配对",proof.path("quote").asText());
        send("GET","classes/" + course + "/studio/v1/" + course + history,ct,"",409);
        revision = archived.path("revision").asLong();
        payload.put("revision",revision);
        current.put("revision",revision);

        // A second device changes the evidence without changing the file id or edition number.
        var second = send("POST",confirm,ct,json.writeValueAsString(Map.of("version",proof.path("version").asLong(),
                "positions",List.of(0),"purpose","更正用途")),200);
        send("GET",path+history,ct,"",409);
        for (var mode : List.of("KEEP","NEXT"))
            send("POST",path+"/library",ct,payload.deepCopy().put("mode",mode).toString(),409);
        draft.put("goal","改过的解释");
        send("PUT",path,ct,payload.toString(),409);
        send("POST",path+"/handoff",ct,current.toString(),409);
        proof.put("version",second.path("version").asLong());
        upload(course,room,id);
        send("PUT",path,ct,payload.toString(),409);
        for (var mode : List.of("KEEP","NEXT"))
            send("POST",path+"/library",ct,payload.deepCopy().put("mode",mode).toString(),409);
        assertThat(send("GET",path+"/library",ct,"",200).path("items")).hasSize(1);
        assertThat(send("GET",path,ct,"",200)).isEqualTo(saved);

        // Historical sources must not prevent a classroom-only save.
        var original = (ObjectNode)saved.path("content").deepCopy();
        original.putArray("narration").addObject().put("code","a=1").put("caption","教师补充");
        var classroom = payload.deepCopy();
        classroom.set("content",original);
        var newState = send("PUT",path,ct,classroom.toString(),200);
        payload.put("revision",newState.path("revision").asLong());
        draft.remove("citations");
        draft.put("probes","教师手改\n历史摘录 · " + proof.path("quote").asText());
        draft.putArray("resourceIds").add(id);
        send("PUT",path,ct,payload.toString(),409);
        draft.putArray("resourceIds");
        assertThat(send("PUT",path,ct,payload.toString(),200).at("/content/draft/probes").asText()).contains("教师手改");
    }

    @Test
    void correctingOneRetestUpdatesBothReportsAndRejectsStaleOrForeignWrites() throws Exception {
        teacherId = createTeacher("studio-retest-teacher");
        long course = addClass("一班"), target = addClass("二班");
        long topic = previewAndSelect(course);
        String ct = "application/json";
        String studio = "classes/" + course + "/studio/v1/";
        String path = studio + target;
        String insights = "knowledge/v1/insights?courseId=" + course + "&graphVersion=1&classId=";
        // Reverse the retest order so a positional join would attribute the wrong outcome to the assisted learner.
        var content = json.readTree("""
            {"draft":{"graphVersion":1,"knowledgeNodeIds":[%d],"resourceIds":[],"type":"HOMEWORK","title":"核对告警",
              "goal":"选择连接键","statement":"对比来源行","aiPolicy":"说明帮助","probes":"为什么不能只看行数",
              "startAt":"2026-12-01T10:10:00","dueAt":"2026-12-02T10:10:00"},
             "observations":[
              {"id":"o1","task":"核对告警","topic":"多键连接","alias":"匿名甲","date":"2026-12-12",
               "facts":"只按线路连接","help":"AI 给出思路","levels":["已展示","需练习","需练习","待核实","待核实"]},
              {"id":"o2","task":"核对告警","topic":"多键连接","alias":"匿名乙","date":"2026-12-12",
               "facts":"已核对日期","help":"独立作答","levels":["已展示","已展示","已展示","待核实","待核实"]}],
             "practice":{"teams":[],"retests":[
              {"source":"o2","due":"2026-12-19","variant":"门店与批次","outcome":"独立通过","evidence":"识别重号批次","date":"2026-12-19"},
              {"source":"o1","due":"2026-12-19","variant":"仓库与货架","outcome":"独立需练习","evidence":"漏查同名货架","date":"2026-12-19"}]}}
            """.formatted(topic));
        var save = json.createObjectNode().put("revision", 0);
        save.set("content", content);
        long revision = send("PUT", path, ct, save.toString(), 200).get("revision").asLong();
        assertThat(revision).isPositive();
        var query = json.createObjectNode().put("task", "核对告警").put("revision", revision).put("knowledgeNodeId", topic);
        assertRetestReports(path, insights + target, query, 1, 1);

        String stale = save.put("revision", revision).toString();
        ((ObjectNode) content.at("/practice/retests/1")).put("outcome", "独立通过").put("evidence", "复核后确认已排除同名货架");
        long corrected = send("PUT", path, ct, save.toString(), 200).get("revision").asLong();
        assertThat(corrected).isGreaterThan(revision);
        send("PUT", path, ct, stale, 409);
        send("POST", path + "/evidence", ct, query.toString(), 409);

        query.put("revision", corrected);
        long other = createTeacher("studio-retest-other");
        sendAs(other, "GET", path, ct, "", 403);
        sendAs(other, "GET", insights + target, ct, "", 403);
        sendAs(other, "POST", path + "/evidence", ct, query.toString(), 403);
        sendAs(other, "PUT", path, ct, json.writeValueAsString(Map.of("revision", corrected, "content", Map.of())), 403);

        var empty = send("GET", studio + course, ct, "", 200);
        assertThat(empty.get("revision").asLong()).isZero();
        assertThat(empty.get("content")).isEqualTo(json.createObjectNode());
        assertThat(send("GET", insights + course, ct, "", 200).get("nodes")).isEmpty();
        var reloaded = send("GET", path, ct, "", 200);
        assertThat(reloaded.get("revision").asLong()).isEqualTo(corrected);
        assertThat(reloaded.get("content")).isEqualTo(content);
        assertRetestReports(path, insights + target, query, 2, 0);
    }

    private void assertRetestReports(String path, String insights, JsonNode query, int passed, int needsPractice) throws Exception {
        var graph = send("GET", insights, "application/json", "", 200);
        var report = send("POST", path + "/evidence", "application/json", query.toString(), 200);
        for (var summary : List.of(graph, report)) {
            assertThat(summary.get("revision").asLong()).isEqualTo(query.get("revision").asLong());
            assertThat(summary.toString()).doesNotContain("匿名甲", "匿名乙", "同名货架", "重号批次");
        }
        assertThat(graph.get("nodes")).hasSize(1);
        var node = graph.at("/nodes/0");
        assertThat(node.get("nodeId").asLong()).isEqualTo(query.get("knowledgeNodeId").asLong());
        assertThat(node.get("observed").asInt()).isEqualTo(2);
        assertThat(report.get("observations").asInt()).isEqualTo(2);
        assertThat(report.at("/all/people").asInt()).isEqualTo(2);
        for (var counts : List.of(node, report.get("all"))) {
            assertThat(counts.get("passed").asInt()).isEqualTo(passed);
            assertThat(counts.get("needsPractice").asInt()).isEqualTo(needsPractice);
            assertThat(counts.get("pending").asInt()).isZero();
        }
        assertThat(report.at("/withAiHelp/people").asInt()).isEqualTo(1);
        assertThat(report.at("/withAiHelp/needsPractice").asInt()).isEqualTo(needsPractice);
    }
}
