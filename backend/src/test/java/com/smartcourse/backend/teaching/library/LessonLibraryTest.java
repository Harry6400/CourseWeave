package com.smartcourse.backend.teaching.library;

import com.smartcourse.backend.teaching.RegisteredTeacherTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.EditionController;
import com.smartcourse.backend.teaching.dto.EditionRequests.Check;
import com.smartcourse.backend.teaching.dto.LessonLibraryRequests.Capture;
import com.smartcourse.backend.teaching.dto.StudioRequests.EvidenceQuery;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.PythonCourse;
import com.smartcourse.backend.teaching.studio.LearningEvidence;
import com.smartcourse.backend.teaching.studio.StudioService;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "spring.datasource.url=jdbc:h2:mem:lesson_library;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/lesson-library-uploads", "spring.jpa.hibernate.ddl-auto=create-drop"
})
class LessonLibraryTest extends RegisteredTeacherTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    @Autowired LessonLibrary library;
    @Autowired StudioService studio;
    @Autowired LearningEvidence evidence;
    @Autowired GraphCommands graph;
    @Autowired EditionController files;
    @Autowired TeachingClassRepository classes;
    @Value("${local.server.port}") int port;
    private long course, room, node;
    private String auth;

    private long classroom() {
        var c = new TeachingClass();
        c.setTeacherId(teacherId);
        c.setClassName("教案测试");
        c.setCourseInfoJson("{\"courseName\":\"" + PythonCourse.TITLE + "\"}");
        c.setSemester("春季");
        c.setStatus("OPEN");
        return classes.saveAndFlush(c).getId();
    }

    @BeforeEach void setup() {
        auth = teacherAuth;
        course = classroom();
        room = classroom();
        node = graph.createNode(auth,
                new CreateKnowledgeNodeRequest(course, null, "多键连接", "M", "", "基础", 1, null), 0L).getId();
    }

    private Capture command(String mode, long revision, String goal, List<Long> attachments) {
        var body = """
             {"draft":{"title":"告警去重","type":"HOMEWORK","graphVersion":1,"knowledgeNodeIds":[%d],"resourceIds":%s,
             "goal":"%s","statement":"匹配来源行","probes":"键是什么","startAt":"","dueAt":"","aiPolicy":"可用于解释报错",
             "plan":{"coverage":[{"goal":"依据","cells":["示例","练习","独立验证"],"checked":true,"private":"不可复制"}],
                "oral":{"topic":"多键连接","questions":["一","二","三","四","五"],"seconds":50,"reason":"内部评语","outcome":"尚未核实"},
                "transfer":{"algorithm":"双键内连接","scenes":["公交","门店"],"columns":["甲","乙","丙","丁"],
                 "level":3,"alias":"学生代号","results":["","","","",""],"hints":["一","","",""]}}},
             "observations":[{"id":"o1","alias":"匿名甲","topic":"多键连接","task":"告警去重","help":"教师示范",
                "facts":"观察依据","date":"周一","levels":["待核实","待核实","待核实","待核实","待核实"]}]}
             """.formatted(node, attachments, goal);
        @SuppressWarnings("unchecked")
        Map<String, Object> content = LessonContents.decode(body, Map.class);
        return new Capture(revision, mode, content);
    }

    private JsonNode request(String suffix, Capture body, int expectedCode) throws Exception {
        String base = "http://127.0.0.1:" + port + "/api/classes/" + course + "/studio/v1/" + room + "/library";
        var builder = HttpRequest.newBuilder(URI.create(base + suffix)).header("Authorization", auth)
                .timeout(Duration.ofSeconds(10));
        if (body != null) builder.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        JsonNode envelope = JSON.readTree(CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString()).body());
        assertThat(envelope.path("code").asInt()).as(envelope.toString()).isEqualTo(expectedCode);
        return envelope.path("data");
    }

    private static void rejects(int code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    @Test void snapshotsRoundTripViaHttpWithoutStudentObservationsAndKeepNotebookEvidence() throws Exception {
        assertThat(request("", null, 200).path("items")).isEmpty();
        var first = command("KEEP", 0, "比较匹配键", List.of());
        var saved = request("", first, 200);
        long revision = saved.path("revision").asLong();
        assertThat(revision).isPositive();
        assertThat(request("", first, 200).path("reused").asBoolean()).isTrue();
        request("", command("NEXT", 0, "过期消息", List.of()), 409);
        var next = request("", command("NEXT", revision, "核对日期", List.of()), 200);
        assertThat(next.at("/summary/edition").asInt()).isEqualTo(2);
        assertThat(next.at("/summary/savedAt").asText()).isNotEmpty();
        var shelf = request("", null, 200);
        assertThat(shelf.path("items")).hasSize(2);
        assertThat(shelf.path("usedChars").asInt()).isPositive();
        assertThat(shelf.toString()).doesNotContain("键是什么", "匿名甲", "核对日期");
        var original = request("/" + saved.at("/summary/id").asLong(), null, 200);
        assertThat(original.at("/draft/goal").asText()).isEqualTo("比较匹配键");
        assertThat(original.at("/draft/plan/oral/questions")).hasSize(5);
        assertThat(original.at("/draft/plan/transfer/columns")).hasSize(4);
        assertThat(original.toString()).doesNotContain("匿名甲", "内部评语", "不可复制", "学生代号", "观察依据", "结果", "尚未核实");
        var book = studio.load(auth, course, room);
        assertThat(book.content()).doesNotContainKey("draft");
        assertThat(book.content().toString()).contains("匿名甲", "内部评语", "学生代号", "核对日期");
        var report = evidence.summarize(auth, course, room, new EvidenceQuery(book.revision(), "告警去重", node));
        assertThat(report.all().people()).isEqualTo(1);
    }

    @Test void authorizesEveryReadAndWriteUnderTheRequestedCourseAndRoom() {
        var save = command("KEEP", 0, "目标", List.of());
        var receipt = library.capture(auth, course, room, save);
        long id = receipt.summary().id();
        assertThat(library.list(auth, course, course).items()).isEmpty();
        rejects(401, () -> library.list(null, course, room));
        rejects(403, () -> library.preview("Bearer user-" + anotherTeacher(), course, room, id));
        rejects(403, () -> library.capture(auth, room, room, save));
        rejects(404, () -> library.preview(auth, course, course, id));
        var closed = classes.findById(room).orElseThrow();
        closed.setStatus("ARCHIVED");
        classes.saveAndFlush(closed);
        rejects(409, () -> library.preview(auth, course, room, id));
        rejects(409, () -> library.list(auth, course, room));
        rejects(409, () -> library.capture(auth, course, room, save));
    }

    @Test void tracksMaterialChangesAndGraphDeletionWithoutSubstitutingAnotherVersion() {
        var sample = new MockMultipartFile("file", "joins.txt", "text/plain", "多键连接".getBytes(StandardCharsets.UTF_8));
        var upload = files.upload(auth, course, "本班讲义", "DOC", null, null, List.of(room), null,
                null, true, true, false, sample, null).getData();
        var save = command("KEEP", 0, "目标", List.of(upload.id()));
        rejects(409, () -> library.capture(auth, course, course, save));
        var receipt = library.capture(auth, course, room, save);
        long id = receipt.summary().id();
        var before = library.preview(auth, course, room, id);
        assertThat(before.files()).singleElement().satisfies(f -> {
            assertThat(f.title()).isEqualTo("本班讲义");
            assertThat(f.available()).isTrue();
            assertThat(f.changed()).isFalse();
        });
        files.confirm(auth, course, upload.id(), new Check(upload.version(), List.of(0), "讲解"));
        assertThat(library.preview(auth, course, room, id).files().get(0).changed()).isTrue();
        files.upload(auth, course, "其他班的换版讲义", "DOC", upload.id(), null, List.of(course), null,
                null, true, true, false, sample, null);
        assertThat(library.preview(auth, course, room, id).files().get(0).available()).isTrue();
        var source = files.list(auth, course).getData().stream().filter(f -> f.id().equals(upload.id())).findFirst().orElseThrow();
        files.upload(auth, course, "本班换版讲义", "DOC", upload.id(), null, source.version(), false, List.of(room),
                null, null, true, true, false, sample, null, source.seriesVersion(), false);
        rejects(409, () -> library.capture(auth, course, room, command("KEEP", receipt.revision(), "目标", List.of(upload.id()))));
        graph.deleteNode(auth, node, 1L);
        var after = library.preview(auth, course, room, id);
        assertThat(after.files().get(0).available()).isFalse();
        assertThat(after.files().get(0).title()).isEmpty();
        assertThat(after.topics().get(0).name()).isEqualTo("多键连接");
        assertThat(after.topics().get(0).currentName()).isNull();
        assertThat(after.graphVersion()).isEqualTo(2);
        assertThat(after.draft().graphVersion()).isOne();
        rejects(409, () -> library.capture(auth, course, room, command("KEEP", receipt.revision(), "目标", List.of())));
    }

    @Test void replacingTheOtherRoomDoesNotInvalidateAnUnchangedLessonOrHideItsSourceHistory() {
        var sample = new MockMultipartFile("file", "joins.txt", "text/plain", "多键连接".getBytes(StandardCharsets.UTF_8));
        var shared = files.upload(auth, course, "共同讲义", "DOC", null, null, null, null,
                null, true, true, false, sample, null).getData();
        var receipt = library.capture(auth, course, room, command("KEEP", 0, "目标", List.of(shared.id())));
        files.upload(auth, course, "其他班的例子", "DOC", shared.id(), null, List.of(course), null,
                null, true, true, false, sample, null);
        var result = library.preview(auth, course, room, receipt.summary().id());
        assertThat(result.files()).singleElement().satisfies(file -> {
            assertThat(file.available()).isTrue();
            assertThat(file.changed()).isFalse();
        });
        var current = files.list(auth, course).getData().stream().filter(file -> file.id().equals(shared.id())).findFirst().orElseThrow();
        assertThat(current.version()).isGreaterThan(current.citationVersion());
        assertThat(library.history(auth, course, room, shared.id(), current.version()).items()).hasSize(1);
        rejects(409, () -> library.history(auth, course, course, shared.id(), current.version()));
    }

    @Test void invalidDraftAndFullNotebookRollBackTogether() {
        var request = command("NEXT", 0, "班级作业", List.of());
        var archived = new ArrayList<>(Collections.nCopies(200, request.content().get("draft")));
        request.content().put("designs", archived);
        rejects(409, () -> library.capture(auth, course, room, request));
        var another = command("KEEP", 0, "班级作业", List.of());
        @SuppressWarnings("unchecked")
        var draft = (Map<String, Object>) another.content().get("draft");
        draft.put("title", "前一课");
        request.content().put("designs", Collections.nCopies(200, draft));
        rejects(400, () -> library.capture(auth, course, room, request));
        request.content().remove("designs");
        draft.put("knowledgeNodeIds", List.of());
        rejects(400, () -> library.capture(auth, course, room, another));
        assertThat(library.list(auth, course, room).items()).isEmpty();
        assertThat(studio.load(auth, course, room).revision()).isZero();
    }

    @SuppressWarnings("unchecked")
    private Capture large(int index, long revision) {
        var request = command("KEEP", revision, "课次目标" + index, List.of());
        var draft = (Map<String, Object>) request.content().get("draft");
        var plan = (Map<String, Object>) draft.get("plan");
        var row = Map.of("goal", "例".repeat(8500), "cells", List.of("讲解", "练习", "变式"), "checked", true);
        plan.put("coverage", Collections.nCopies(40, row));
        return request;
    }

    @Test void capacityAppliesToNewVersionsOnlyAndNeverClearsTheExistingDraft() {
        long revision = 0;
        for (int i = 1; i <= 11; i++) {
            var receipt = library.capture(auth, course, room, large(i, revision));
            assertThat(receipt.summary().edition()).isEqualTo(i);
            revision = receipt.revision();
        }
        var full = large(12, revision);
        rejects(409, () -> library.capture(auth, course, room, full));
        var current = studio.load(auth, course, room);
        assertThat(current.revision()).isEqualTo(revision);
        assertThat(JSON.valueToTree(current.content()).at("/draft/goal").asText()).isEqualTo("课次目标11");
        var duplicate = library.capture(auth, course, room, large(11, revision));
        assertThat(duplicate.reused()).isTrue();
        var shelf = library.list(auth, course, room);
        assertThat(shelf.items()).hasSize(11);
        assertThat(shelf.usedChars()).isLessThan(shelf.maxChars());
    }

    @Test void duplicateDeliveryAndConcurrentWritersDoNotClobberTheNotebook() throws Exception {
        var command = command("NEXT", 0, "同一课次", List.of());
        var pool = Executors.newFixedThreadPool(4);
        var start = new CountDownLatch(1);
        try {
            List<Future<LessonLibrary.Receipt>> requests = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                requests.add(pool.submit(() -> {
                    start.await();
                    return library.capture(auth, course, room, command);
                }));
            }
            start.countDown();
            Set<Long> ids = new HashSet<>();
            for (var call : requests) ids.add(call.get(10, TimeUnit.SECONDS).summary().id());
            assertThat(ids).hasSize(1);
            assertThat(library.list(auth, course, room).items()).hasSize(1);
            rejects(409, () -> library.capture(auth, course, room, command("NEXT", 0, "别的课次", List.of())));
            assertThat(studio.load(auth, course, room).revision()).isEqualTo(requests.get(0).get().revision());
        } finally {
            pool.shutdownNow();
        }
    }
}
