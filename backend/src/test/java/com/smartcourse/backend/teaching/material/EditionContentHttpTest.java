package com.smartcourse.backend.teaching.material;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.*;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.service.MaterialEvidence;
import com.smartcourse.backend.teaching.service.PythonCourse;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "spring.datasource.url=jdbc:h2:mem:teaching_files;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class EditionContentHttpTest {
    @TempDir static Path root;
    @DynamicPropertySource
    static void directories(DynamicPropertyRegistry config) {
        config.add("file.upload-dir", () -> root.resolve("public").toString());
        config.add("teaching.material-private-dir", () -> root.resolve("originals").toString());
    }

    @Value("${local.server.port}") int port;
    @Autowired TeachingClassRepository classes;
    @Autowired UserRepository users;
    @Autowired ClassStudentRepository roster;
    @Autowired EditionService editions;
    @Autowired com.smartcourse.backend.teaching.repository.CourseResourceRepository resources;
    @Autowired GraphCommands graph;
    private static final String BASE = "/api/resources/v1/editions";
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    private long teacher, course, room;

    private long user(String type) {
        var user = new User();
        user.setUserType(type);
        user.setRealName("测试账号");
        user.setUsername("case-" + UUID.randomUUID());
        user.setStatus("ENABLED");
        user.setPasswordHash("unused");
        return users.saveAndFlush(user).getId();
    }

    private long enrolled(long group) {
        long id = user("STUDENT");
        var member = new ClassStudent();
        member.setClassId(group);
        member.setStudentId(id);
        member.setJoinedAt(LocalDateTime.now());
        member.setStatus("ACTIVE");
        roster.saveAndFlush(member);
        return id;
    }

    private long group() {
        var c = new TeachingClass();
        c.setTeacherId(teacher);
        c.setClassName("同名教学班");
        c.setSemester("秋");
        c.setCourseInfoJson("{\"courseName\":\"" + PythonCourse.TITLE + "\"}");
        c.setStatus("OPEN");
        return classes.saveAndFlush(c).getId();
    }

    @BeforeEach
    void arrange() {
        teacher = user("TEACHER");
        course = group();
        room = group();
    }

    @Test
    void classCopyIsAttachableOnlyInItsOwnClassAndCourse() {
        var file = new CourseResource();
        file.setClassId(room);
        file.setUploaderId(teacher);
        file.setResourceTitle("二班复用讲义");
        file.setResourceType("DOC");
        file.setPreviewStatus("READY");
        file.setSortOrder(0);
        file.setDownloadEnabled(true);
        var selected = Set.of(resources.saveAndFlush(file).getId());
        String auth = "Bearer user-" + teacher;
        assertThat(editions.attachments(auth, course, room, selected)).singleElement()
                .satisfies(f -> assertThat(f.title()).isEqualTo("二班复用讲义"));
        assertThatThrownBy(() -> editions.attachments(auth, course, course, selected))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> editions.attachments(auth, room, room, selected))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> editions.attachments(auth, course, group(), selected))
                .isInstanceOf(BusinessException.class);
    }

    private HttpRequest.Builder request(long who, String path) {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10));
        if (who > 0) builder.header("Authorization", "Bearer user-" + who);
        return builder;
    }

    private JsonNode envelope(HttpRequest request, int expected) throws Exception {
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        var body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).as("%s %s", request.uri(), body).isEqualTo(expected);
        return body.path("data");
    }

    private HttpResponse<String> read(long who, String path, int status, String... range) throws Exception {
        var req = request(who, path);
        if (range.length > 0) req.header("Range", range[0]);
        var response = client.send(req.GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("%s %s", path, response.body()).isEqualTo(status);
        return response;
    }

    private JsonNode upload(String filename, String extra, int code) throws Exception {
        var part = "--cw\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + filename
                + "\"\r\nContent-Type: text/html\r\n\r\nprint('class')\r\n--cw--\r\n";
        return envelope(request(teacher, BASE + "?courseId=" + course + "&resourceTitle=demo&resourceType=CODE" + extra)
                .header("Content-Type", "multipart/form-data; boundary=cw")
                .POST(HttpRequest.BodyPublishers.ofString(part)).build(), code);
    }

    private void edit(long file, long version, String flags, int code) throws Exception {
        String body = "{\"version\":" + version + ",\"metadata\":{\"resourceTitle\":\"demo\"}" + flags + "}";
        envelope(request(teacher, BASE + "/" + file + "?courseId=" + course)
                .header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString(body)).build(), code);
    }

    private String start(long who, String path) throws Exception {
        var response = envelope(request(who, path + "/preview").POST(HttpRequest.BodyPublishers.noBody()).build(), 200);
        return path + "/preview/" + response.get("id").asText();
    }

    @Test void draftIsTeacherOnlyThenPublishedToOneRoomAndWithdrawnDuringPreview() throws Exception {
        var draft = upload("example.py", "&draft=true", 200);
        long id = draft.path("id").asLong(), version = draft.path("version").asLong();
        String url = draft.path("fileUrl").asText();
        assertThat(url).isEqualTo(BASE + "/" + id + "/content");
        assertThat(draft.path("draft").asBoolean()).isTrue();
        assertThat(draft.path("audience").asText()).isEqualTo("DRAFT");
        assertThat(draft.toString()).doesNotContain("originalKey", "/uploads/", "target/");
        long other = enrolled(course), target = enrolled(room);
        read(0, url, 401);
        read(user("TEACHER"), url, 404);
        read(other, url, 404);
        read(target, url, 404);
        assertThat(envelope(request(other, "/api/resources").GET().build(), 200).path("records")).isEmpty();
        assertThatThrownBy(() -> editions.attachments("Bearer user-" + teacher, course, course, Set.of(id)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("未对当前班开放");
        var preview = read(teacher, url, 200);
        assertThat(preview.body()).isEqualTo("print('class')");
        assertThat(preview.headers().firstValue("Content-Type").orElse("")).startsWith("text/plain");
        assertThat(preview.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(preview.headers().firstValue("X-Content-Type-Options")).contains("nosniff");

        edit(id, version, "", 200);
        read(target, url, 404);
        edit(id, version, ",\"draft\":false", 409);
        edit(id, version + 1, ",\"draft\":false,\"audience\":[" + room + "]", 200);
        read(other, url, 404);
        assertThat(envelope(request(target, "/api/resources?classId=" + room).GET().build(), 200)
                .path("records")).hasSize(1);
        var download = read(target, url + "?download=true", 200);
        assertThat(download.headers().firstValue("Content-Disposition").orElse("")).startsWith("attachment");
        assertThat(download.headers().firstValue("Content-Type")).contains("application/octet-stream");
        String path = start(target, url);
        var chunk = read(0, path, 206, "bytes=0-4");
        assertThat(chunk.body()).isEqualTo("print");
        assertThat(chunk.headers().firstValue("Content-Range").orElse("")).startsWith("bytes 0-4/");
        assertThat(HttpClient.newHttpClient().send(request(0, path).GET().build(),
                HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(404);
        edit(id, version + 2, ",\"draft\":true", 200);
        read(0, path, 404, "bytes=4-6");
        read(target, url, 404);
        read(teacher, url, 200);
    }

    @Test void listingAndContentBothHonorEnrollmentAndAccountChanges() throws Exception {
        var file = upload("visible.py", "", 200);
        String path = file.path("fileUrl").asText();
        String metadata = "/api/resources/" + file.path("id").asLong();
        long student = enrolled(course);
        envelope(request(student, metadata).GET().build(), 200);
        String media = start(student, path);

        var link = roster.findByStudentIdAndDeletedFalse(student).get(0);
        link.setStatus("INACTIVE");
        roster.saveAndFlush(link);
        envelope(request(student, metadata).GET().build(), 404);
        read(0, media, 404);
        assertThat(envelope(request(student, "/api/resources").GET().build(), 200)
                .path("records").size()).isZero();

        link.setStatus("ACTIVE");
        roster.saveAndFlush(link);
        var account = users.findById(student).orElseThrow();
        account.setStatus("DISABLED");
        users.saveAndFlush(account);
        envelope(request(student, metadata).GET().build(), 403);
        read(0, media, 404);

        var teacherAccount = users.findById(teacher).orElseThrow();
        teacherAccount.setStatus("DISABLED");
        users.saveAndFlush(teacherAccount);
        read(teacher, path, 404);
    }

    private JsonNode rematch(long id, long version, int code) throws Exception {
        return envelope(request(teacher, "/api/ai/knowledge-extract?courseId=" + course + "&version=" + version)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"resourceId\":" + id + "}")).build(), code);
    }

    @Test void rematchCannotRetargetAnotherCourseOrFollowAReplacementBehindTheTeachersBack() throws Exception {
        String auth = "Bearer user-" + teacher;
        var first = upload("previous.py", "", 200);
        long oldId = first.get("id").asLong();
        var previous = editions.detail(auth, course, oldId);
        assertThatThrownBy(() -> editions.rematch(room, oldId, previous.version(), List.of()))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(404));
        var next = upload("current.py", "&previousId=" + oldId + "&previousVersion=" + previous.version(), 200);
        var current = editions.detail(auth, course, next.get("id").asLong());
        assertThat(current.previousId()).isEqualTo(oldId);
        rematch(oldId, previous.version(), 409);
        assertThat(editions.detail(auth, course, oldId)).isEqualTo(previous);
        assertThat(editions.detail(auth, course, current.id())).isEqualTo(current);
    }

    @Test void staleRematchCannotOverwriteReviewAndRetryDoesNotConfirmNewCandidates() throws Exception {
        String auth = "Bearer user-" + teacher;
        graph.createNode(auth, new CreateKnowledgeNodeRequest(course, null, "print", "P",
                null, "基础", 1, null), 0L);
        var file = upload("lesson.py", "", 200);
        long id = file.get("id").asLong();
        long version = file.get("version").asLong();
        var reviewed = editions.confirm(auth, course, id, version, List.of(0), "教师已核对");
        var added = graph.createNode(auth, new CreateKnowledgeNodeRequest(course, null, "class", "C",
                null, "基础", 1, null), 1L).getId();
        rematch(id, version, 409);
        assertThat(editions.detail(auth, course, id)).isEqualTo(reviewed);

        var result = rematch(id, reviewed.version(), 200);
        var summary = json.readTree(result.get("resultJson").asText());
        assertThat(summary.get("source").asText()).isEqualTo("LOCAL");
        var updated = editions.detail(auth, course, id);
        assertThat(updated.hits()).extracting(MaterialEvidence.Hit::nodeId).contains(added);
        assertThat(updated.version()).isGreaterThan(reviewed.version());
        assertThat(updated.confirmed()).isEqualTo(reviewed.confirmed());
        assertThat(updated.purpose()).isEqualTo(reviewed.purpose());
    }

    private JsonNode uploadVideo(String subtitle) throws Exception {
        String body = "--cw\r\nContent-Disposition: form-data; name=\"file\"; filename=\"demo.mp4\"\r\n"
                + "Content-Type: video/mp4\r\n\r\nsynthetic\r\n"
                + "--cw\r\nContent-Disposition: form-data; name=\"subtitle\"; filename=\"demo.srt\"\r\n"
                + "Content-Type: text/plain\r\n\r\n" + subtitle + "\r\n--cw--\r\n";
        return envelope(request(teacher, BASE + "?courseId=" + course + "&resourceTitle=demo&resourceType=VIDEO")
                .header("Content-Type", "multipart/form-data; boundary=cw")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), 200);
    }

    @Test void rematchNeedsSavedCaptionHitsAndReusesTheirPhysicalPositionEvenAtSecondZero() throws Exception {
        String auth = "Bearer user-" + teacher;
        long node = graph.createNode(auth, new CreateKnowledgeNodeRequest(course, null, "print", "P",
                null, "基础", 1, null), 0L).getId();
        var empty = uploadVideo("");
        long silentId = empty.get("id").asLong();
        var before = editions.detail(auth, course, silentId);
        assertThat(before.hits()).isEmpty();
        rematch(silentId, before.version(), 422);
        assertThat(editions.detail(auth, course, silentId)).isEqualTo(before);

        var file = uploadVideo("1\r\n00:00:00,000 --> 00:00:03,000\r\nprint('demo')");
        long id = file.get("id").asLong();
        var reviewed = editions.confirm(auth, course, id, file.get("version").asLong(), List.of(0), "首段讲解");
        var result = rematch(id, reviewed.version(), 200);
        var summary = json.readTree(result.get("resultJson").asText());
        assertThat(summary.get("source").asText()).isEqualTo("SAVED");
        assertThat(summary.get("candidates")).hasSize(1);
        var candidate = summary.at("/candidates/0");
        assertThat(candidate.get("nodeId").asLong()).isEqualTo(node);
        assertThat(candidate.get("number").asInt()).isOne();
        assertThat(candidate.get("second").asInt(-1)).isZero();
        assertThat(summary.toString()).doesNotContain("print", "首段讲解");
        assertThat(rematch(id, reviewed.version(), 200).get("id")).isEqualTo(result.get("id"));
        assertThat(editions.detail(auth, course, id)).isEqualTo(reviewed);
    }

    @Test void classroomCitationIsBoundToTheCurrentGraphRoomAndEditionEvenWhenHistoryIsReadable() throws Exception {
        String auth = "Bearer user-" + teacher;
        long node = graph.createNode(auth, new CreateKnowledgeNodeRequest(course, null, "print", "P",
                null, "基础", 1, null), 0L).getId();
        var file = upload("lesson.py", "&audience=" + room, 200);
        long id = file.get("id").asLong();
        assertThat(file.path("hits")).hasSize(1);
        var confirmed = editions.confirm(auth, course, id, file.get("version").asLong(), List.of(0), "教学提示");
        String detail = BASE + "/" + id;
        String link = detail + "/citation?courseId=" + course + "&classId=" + room + "&graphVersion=1"
                + "&nodeId=" + node + "&revision=1&version=" + confirmed.version();
        var citation = envelope(request(teacher, link).GET().build(), 200);
        assertThat(citation.get("confirmed")).hasSize(1);
        assertThat(citation.get("classId").asLong()).isEqualTo(room);
        assertThat(citation.at("/confirmed/0/quote").asText()).contains("print");
        assertThat(citation.toString()).doesNotContain("\"hits\"", "教学提示", "audience", "originalKey");
        envelope(request(user("TEACHER"), link).GET().build(), 403);
        envelope(request(teacher, link.replace("classId=" + room, "classId=" + course)).GET().build(), 403);
        envelope(request(teacher, link.replace("graphVersion=1", "graphVersion=0")).GET().build(), 409);
        envelope(request(teacher, link.replace("revision=1", "revision=2")).GET().build(), 409);
        envelope(request(teacher, link.replace("version=" + confirmed.version(), "version=987")).GET().build(), 409);
        upload("lesson.py", "&previousId=" + id + "&previousVersion=" + confirmed.version(), 200);
        envelope(request(teacher, link).GET().build(), 409);
        var history = envelope(request(teacher, detail + "?courseId=" + course).GET().build(), 200);
        assertThat(history.at("/confirmed/0/quote").asText()).contains("print");
    }

    @Test void currentClassroomReadRejectsWithdrawnQuotesAndArchivedClasses() throws Exception {
        String auth = "Bearer user-" + teacher;
        long node = graph.createNode(auth, new CreateKnowledgeNodeRequest(course, null, "print", "P",
                null, "基础", 1, null), 0L).getId();
        var file = upload("lesson.py", "", 200);
        long id = file.get("id").asLong();
        var published = editions.confirm(auth, course, id, file.get("version").asLong(), List.of(0), "课堂示范");
        String url = BASE + "/" + id + "/citation?courseId=" + course + "&classId=" + room + "&graphVersion=1"
                + "&nodeId=" + node + "&revision=1&version=";
        var withdrawn = editions.confirm(auth, course, id, published.version(), List.of(), "撤销引文");
        envelope(request(teacher, url + published.version()).GET().build(), 409);
        envelope(request(teacher, url + withdrawn.version()).GET().build(), 409);
        var restored = editions.confirm(auth, course, id, withdrawn.version(), List.of(0), "课堂示范");
        envelope(request(teacher, url + restored.version()).GET().build(), 200);
        var archived = classes.findById(room).orElseThrow();
        archived.setStatus("ARCHIVED");
        classes.saveAndFlush(archived);
        envelope(request(teacher, url + restored.version()).GET().build(), 403);
    }

    @Test void replacingAFileRetainsAccessScopeAndPreservesOnlyTheTeachersHistory() throws Exception {
        long member = enrolled(room), other = enrolled(course);
        var first = upload("lesson.py", "&audience=" + room + "&downloadEnabled=false", 200);
        String original = first.get("fileUrl").asText();
        long id = first.get("id").asLong();
        read(member, original + "?download=true", 403);
        String path = start(member, original);
        read(0, path, 200);
        envelope(request(member, path).DELETE().build(), 200);
        read(0, path, 404);
        var stale = start(member, original);
        long before = stored();
        upload("failed.py", "&previousId=" + id + "&previousVersion=789", 409);
        assertThat(stored()).isEqualTo(before);
        var second = upload("edition.py", "&previousId=" + id + "&previousVersion=" + first.path("version").asLong(), 200);
        String current = second.path("fileUrl").asText();
        assertThat(second.get("audience")).isEqualTo(first.get("audience"));
        read(teacher, original, 200);
        read(member, original, 404);
        read(0, stale, 404);
        read(member, current, 200);
        read(other, current, 404);
        var c = classes.findById(room).orElseThrow();
        c.setStatus("ARCHIVED");
        classes.saveAndFlush(c);
        read(member, current, 404);
        assertThat(stored()).isEqualTo(before + 1);
        assertThat(root.resolve("public")).doesNotExist();
    }

    private static long stored() throws Exception {
        try (var paths = Files.walk(root.resolve("originals"))) {
            return paths.filter(Files::isRegularFile).count();
        }
    }

    @Test void unsupportedInlineContentCanOnlyBeDownloadedAndRangeRequestsAreBounded() throws Exception {
        String url = upload("data.html", "", 200).get("fileUrl").asText();
        read(teacher, url, 415);
        read(teacher, url + "?download=true", 200);
        var clip = upload("demo.mp4", "", 200).get("fileUrl").asText();
        var path = start(teacher, clip);
        assertThat(read(0, path, 206, "bytes=0-3").headers().firstValue("Content-Type")).contains("video/mp4");
        read(0, path, 416, "bytes=0-1,3-5");
    }

    @Test void notebookMatchesSourceCellsWithPhysicalPositionsOnly() throws Exception {
        var content = """
                {"nbformat":4,"cells":[{"cell_type":"raw","source":"draft"},
                {"cell_type":"code","source":"pd.read_csv('data')","outputs":[{"text":"private"}]}]}
                """.getBytes(StandardCharsets.UTF_8);
        assertThat(MaterialEvidence.parse("lecture.ipynb", content)).singleElement().satisfies(part -> {
            assertThat(part.number()).isEqualTo(2);
            assertThat(part.location()).isEqualTo("第2个单元格");
            assertThat(part.text()).doesNotContain("private", "draft");
        });
    }
}
