package com.smartcourse.backend.teaching.grounding;

import com.smartcourse.backend.teaching.RegisteredTeacherTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.EditionController;
import com.smartcourse.backend.teaching.controller.StudioController;
import com.smartcourse.backend.teaching.dto.StudioRequests.Memory;
import com.smartcourse.backend.teaching.dto.StudioRequests.Prompt;
import com.smartcourse.backend.teaching.dto.EditionRequests.Check;
import com.smartcourse.backend.teaching.dto.EditionRequests.ReadCitation;
import com.smartcourse.backend.teaching.dto.GroundingRequests.Generate;
import com.smartcourse.backend.teaching.dto.GroundingRequests.Query;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeEdgeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.material.EditionService.Detail;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.PythonCourse;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:grounded;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/grounding-tests", "spring.jpa.hibernate.ddl-auto=create-drop",
        "ai.provider=direct", "ai.model=test-model", "ai.api-key=test-only"
})
class GroundedPromptsTest extends RegisteredTeacherTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicReference<JsonNode> outbound = new AtomicReference<>();
    private static final AtomicInteger calls = new AtomicInteger();
    private static final AtomicReference<Runnable> duringCall = new AtomicReference<>();
    private static final String QUESTION = """
            {"ref":"S1","prompt":"复制一行有什么影响？","expected":"核对重复键","variation":"撤掉重复行再试","support":"多键连接"}
            """.strip();
    private static final AtomicReference<String> answer = new AtomicReference<>();
    private static HttpServer server;
    @Autowired TeachingClassRepository classes;
    @Autowired GraphCommands graph;
    @Autowired EditionController materials;
    @Autowired StudioController studio;
    @Autowired GroundedPrompts prompts;
    @Autowired EvidenceSearch search;
    private String auth;
    private long course, room, id;
    private Query query;

    @DynamicPropertySource
    static void model(DynamicPropertyRegistry env) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                var messages = JSON.readTree(exchange.getRequestBody()).path("messages");
                var payload = messages.get(1).path("content");
                outbound.set(payload.asText().startsWith("{") ? JSON.readTree(payload.asText()) : payload);
                var callback = duringCall.getAndSet(null);
                if (callback != null) callback.run();
                byte[] body = JSON.writeValueAsBytes(Map.of("choices", List.of(Map.of("message", Map.of("content",answer.get())))));
                exchange.sendResponseHeaders(200,body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        env.add("ai.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
    }

    @AfterAll static void stop() { if (server != null) server.stop(0); }

    private long classroom() {
        var row = new TeachingClass();
        row.setTeacherId(teacherId);
        row.setClassName("内部班级");
        row.setCourseInfoJson("{\"courseName\":\"" + PythonCourse.TITLE + "\"}");
        row.setSemester("秋");
        row.setStatus("OPEN");
        return classes.saveAndFlush(row).getId();
    }

    private long node(String name, long version) {
        return graph.createNode(auth, new CreateKnowledgeNodeRequest(course, null, name, name, null, "基础",
                null, null), version).getId();
    }

    @BeforeEach void init() {
        auth = teacherAuth;
        course = classroom();
        room = classroom();
        id = node("多键连接", 0);
        query = new Query(1L, List.of(id), "用反例解释连接键");
        answer.set("{\"questions\":[" + QUESTION + "]}");
        calls.set(0);
        duringCall.set(null);
    }

    private Detail upload(String content, Long previous, List<Long> audience, boolean approve) {
        var file = new MockMultipartFile("file", "lesson.txt", "text/plain", content.getBytes(StandardCharsets.UTF_8));
        var draft = materials.upload(auth,course,"内部教材","DOC",previous,null,audience,null,null,
                true,true,false,file,null).getData();
        return approve ? materials.confirm(auth,course,draft.id(),new Check(draft.version(),List.of(0),"说明")).getData() : draft;
    }

    private Generate selected(Query q) {
        var report = search.find(auth, course, room, q);
        assertThat(report.matches()).hasSize(1);
        return new Generate(q.graphVersion(),q.knowledgeNodeIds(),q.goal(),List.of(report.matches().get(0).key()));
    }

    private static void rejects(int code, org.assertj.core.api.ThrowableAssert.ThrowingCallable work) {
        assertThatThrownBy(work).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getCode()).isEqualTo(code));
    }

    @Test void plainPromptsCannotOptIntoAnUnreviewedPreferenceOrAnArchivedRoom() {
        studio.remember(auth, course, room, new Memory(0L, "LONG", "换一个情境口头讲解"));
        var legacy = JSON.convertValue(Map.of("topic","多键连接","goal","解释字段","includeMemory",true), Prompt.class);
        rejects(409, () -> studio.generate(auth, course, room, legacy));
        var archived = classes.findById(room).orElseThrow();
        archived.setStatus("ARCHIVED");
        classes.saveAndFlush(archived);
        var noMemory = JSON.convertValue(Map.of("topic","多键连接","goal","解释字段"), Prompt.class);
        rejects(409, () -> studio.generate(auth, course, room, noMemory));
        assertThat(calls).hasValue(0);
    }

    @Test void plainPromptsCheckTheApprovedRevisionBeforeAndAfterTheModelCall() {
        var a = studio.remember(auth, course, room, new Memory(0L, "LONG", "先预测再揭示")).getData();
        var approved = new Prompt("多键连接", "解释字段", true, a.revision(), 1L);
        var b = studio.remember(auth, course, room, new Memory(a.revision(), "LONG", "改用反例")).getData();
        rejects(409, () -> studio.generate(auth, course, room, approved));
        rejects(409, () -> studio.generate(auth, course, room,
                new Prompt("多键连接", "解释字段", true, b.revision(), 0L)));
        rejects(403, () -> studio.generate("Bearer user-" + anotherTeacher(), course, room, approved));
        assertThat(calls).hasValue(0);
        answer.set("请解释少一个键的影响。");
        var reviewed = new Prompt("多键连接", "解释字段", true, b.revision(), 1L);
        assertThat(studio.generate(auth,course,room,reviewed).getData()).isEqualTo(answer.get());
        assertThat(outbound.get().asText()).isEqualTo("知识点 多键连接\n目标 解释字段\n教学偏好 改用反例");
        duringCall.set(() -> studio.remember(auth, course, room, new Memory(b.revision(), "OFF", "")));
        rejects(409, () -> studio.generate(auth, course, room, reviewed));
        assertThat(calls).hasValue(2);
        var last = studio.get(auth,course,room).getData();
        rejects(409, () -> studio.generate(auth,course,room,
                new Prompt("多键连接","解释字段", true, last.revision(), 1L)));
        studio.generate(auth,course,room,new Prompt("多键连接","解释字段", false, null, null));
        assertThat(outbound.get().asText()).isEqualTo("知识点 多键连接\n目标 解释字段");
        assertThat(calls).hasValue(3);
    }

    @Test void isolatesApprovedCurrentMaterialByRoomCourseAndGraph() {
        upload("多键连接 尚未确认", null, null, false);
        upload("多键连接 别班材料", null, List.of(course), true);
        var old = upload("多键连接 已被替换", null, null, true);
        upload("多键连接 新版未确认", old.id(), null, false);
        assertThat(search.find(auth,course,room,query).matches()).isEmpty();
        var first = node("文件读取",1);
        var related = node("分组聚合",2);
        graph.createEdge(auth,new CreateKnowledgeEdgeRequest(first,id,"PRECEDES",null),3L);
        graph.createEdge(auth,new CreateKnowledgeEdgeRequest(related,id,"RELATED",null),4L);
        upload("文件读取 先识别字段类型。", null, null, true);
        upload("分组聚合 用于统计。", null, null, true);
        var current = new Query(5L, List.of(id), "");
        var result = search.find(auth,course,room,current);
        assertThat(result.matches()).singleElement().satisfies(s -> {
            assertThat(s.role()).isEqualTo("PREREQUISITE");
            assertThat(s.nodeId()).isEqualTo(first);
        });
        assertThat(result.uncovered()).containsExactly("多键连接");
        rejects(409, () -> search.find(auth,course,room,query));
        rejects(403, () -> search.find(auth,course,999999L,current));
        rejects(403, () -> search.find("Bearer user-" + anotherTeacher(),course,room,current));
        rejects(422, () -> search.find(auth,course,room,new Query(5L,List.of(999999L),"")));
        rejects(400, () -> search.find(auth,course,room,new Query(5L,List.of(id,id),"")));
        var archived = classes.findById(room).orElseThrow();
        archived.setStatus("ARCHIVED");
        classes.saveAndFlush(archived);
        rejects(409, () -> search.find(auth,course,room,current));
        assertThat(calls).hasValue(0);
    }

    @Test void distinguishGoalTermsFromGraphOnlySourcesWithoutCallingAModel() {
        upload("多键连接 要检查重复键。", null, null, true);
        for (var text : List.of("如何计算快递费用", "员工轮班规则", "")) {
            var report = search.find(auth, course, room, new Query(1L, List.of(id), text));
            assertThat(report.matches()).singleElement().satisfies(s -> {
                assertThat(s.role()).isEqualTo("DIRECT");
                assertThat(s.lexicalMatch()).isFalse();
            });
        }
        assertThat(search.find(auth, course, room, query).matches()).singleElement()
                .satisfies(s -> assertThat(s.lexicalMatch()).isTrue());
        assertThat(calls).hasValue(0);
    }

    @Test void suggestOnlyTheCheckedDirectKeyAndKeepAnAmbiguousGoalManual() {
        upload("多键连接 trips.merge(events, on=['line','day'])", null, null, true);
        var result = search.find(auth, course, room, new Query(1L, List.of(id), "多键连接"));
        assertThat(result.matches()).hasSize(1);
        assertThat(result.suggestedKey()).isEqualTo(result.matches().get(0).key());
        assertThat(result.matches().get(0).operation().name()).isEqualTo("MULTIPLE_KEYS");
        var source = result.matches().get(0);
        var request = new ReadCitation(course, room, 1L, id, source.revision(), source.version());
        var original = materials.citation(auth, source.resourceId(), request).getData();
        assertThat(source.fragmentNumber()).isPositive();
        assertThat(original.confirmed()).anyMatch(hit ->
                hit.number() == source.fragmentNumber() && hit.quote().equals(source.quote()));
        rejects(409, () -> materials.citation(auth, source.resourceId(),
                new ReadCitation(course, room, 1L, id, source.revision(), source.version() + 1)));
        var other = search.find(auth, course, room, new Query(1L, List.of(id), "解释资料中的线路"));
        assertThat(other.suggestedKey()).isNull();
        assertThat(other.selectionNote()).contains("手动勾选");
        assertThat(calls).hasValue(0);
    }

    @Test void localKeyDeclarationSupportsSelectionButStaysOutsideTheModelPayload() {
        var file = new MockMultipartFile("file", "exercise.ipynb", "application/json", """
                {"nbformat":4,"nbformat_minor":5,"metadata":{},"cells":[
                  {"cell_type":"code","execution_count":null,"metadata":{},"outputs":[],
                   "source":["fields = ['branch', 'date']\\n",
                    "pairs = log.merge(books, on=fields, validate='one_to_many')\\n",
                    "sample = books.drop_duplicates('id')"]}]}
                """.getBytes(StandardCharsets.UTF_8));
        var draft = materials.upload(auth,course,"示例","DOC",null,null,null,null,null,
                true,true,false,file,null).getData();
        materials.confirm(auth,course,draft.id(),new Check(draft.version(),List.of(0),"说明"));
        var result = search.find(auth,course,room,new Query(1L,List.of(id),"多键连接"));
        assertThat(result.matches()).hasSize(1);
        var match = result.matches().get(0);
        assertThat(result.suggestedKey()).isEqualTo(match.key());
        assertThat(result.selectionNote()).contains("上一行");
        assertThat(GroundedPrompts.context("多键连接", result.matches())).doesNotContain("fields =", "drop_duplicates");
        assertThat(calls).hasValue(0);
    }

    @Test void sameLineInTwoBooksMustNotLookUniqueAfterRanking() {
        var line = "多键连接 trips.merge(events, on=['line','day'])";
        upload(line, null, null, true);
        upload(line, null, null, true);
        var result = search.find(auth, course, room, new Query(1L, List.of(id), "多键连接"));
        assertThat(result.matches()).hasSize(1);
        assertThat(result.suggestedKey()).isNull();
        assertThat(result.selectionNote()).contains("多处");
        assertThat(calls).hasValue(0);
    }

    @Test void externalRequestContainsOnlyReviewedDataAndOpaqueLabels() {
        upload("多键连接 要检查重复键。",null,null,true);
        var choice = selected(query);
        var result = prompts.generate(auth, course, room, choice);
        assertThat(result.questions()).singleElement().satisfies(q -> {
            assertThat(q.key()).isEqualTo(choice.keys().get(0));
            assertThat(q.expected()).isEqualTo("核对重复键");
        });
        assertThat(outbound.get().size()).isEqualTo(2);
        assertThat(outbound.get().at("/sources/0").size()).isEqualTo(3);
        assertThat(outbound.get().at("/sources/0/ref").asText()).isEqualTo("S1");
        assertThat(outbound.get().toString()).doesNotContain("内部教材","内部班级",choice.keys().get(0),auth);
        assertThat(calls).hasValue(1);
    }

    @Test void refusesChangedGoalStaleEditionPrivacyAndDuplicateRequestsBeforeCallingModel() {
        var edition = upload("多键连接，核对一对多关系",null,null,true);
        var choice = selected(query);
        rejects(409, () -> prompts.generate(auth,course,course,choice));
        rejects(409, () -> prompts.generate(auth,course,room,new Generate(1L,List.of(id),"另一个目标",choice.keys())));
        rejects(400, () -> prompts.generate(auth,course,room,new Generate(1L,List.of(id),"测试",
                List.of(choice.keys().get(0),choice.keys().get(0)))));
        var sensitive = selected(new Query(1L,List.of(id),"请检查手机号字段"));
        rejects(422, () -> prompts.generate(auth,course,room,sensitive));
        upload("多键连接 新版",edition.id(),null,true);
        rejects(409, () -> prompts.generate(auth,course,room,choice));
        assertThat(calls).hasValue(0);
    }

    @Test void rejectsFabricatedQuoteAndRechecksVisibilityAfterTheModelCompletes() {
        var old = upload("多键连接，核对重复键",null,null,true);
        var choice = selected(query);
        String valid = answer.get();
        answer.set(valid.replace("多键连接","捏造引文"));
        rejects(502, () -> prompts.generate(auth,course,room,choice));
        answer.set(valid);
        duringCall.set(() -> upload("多键连接 变更中",old.id(),List.of(room),true));
        rejects(409, () -> prompts.generate(auth,course,room,choice));
        assertThat(calls).hasValue(2);
    }

    @Test void changingAnotherClassDuringModelCallDoesNotRetireTheSourceForThisClass() {
        var old = upload("多键连接，核对重复键",null,null,true);
        var choice = selected(query);
        duringCall.set(() -> upload("多键连接 另一个班的变式",old.id(),List.of(course),true));
        assertThat(prompts.generate(auth,course,room,choice)).isNotNull();
        assertThat(calls).hasValue(1);
        assertThat(selected(query).keys()).isEqualTo(choice.keys());
    }

    @Test void malformedModelRepliesNeverPartiallyApply() {
        upload("多键连接，核对重复键",null,null,true);
        var matches = search.find(auth,course,room,query).matches();
        String valid = answer.get();
        for (String bad : List.of("{}", valid.replace("S1","S2"), valid + " extra",
                valid.replace("\"ref\"", "\"ref\":\"S1\",\"ref\""), valid.replace("多键连接","多"))) {
            rejects(502, () -> GroundedPrompts.parse(bad,matches));
        }
        rejects(502, () -> GroundedPrompts.parse("{\"questions\":[" + QUESTION + "," + QUESTION + "]}",
                List.of(matches.get(0), matches.get(0))));
    }
}
