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
    @Autowired MaterialEditionRepository editionRepository;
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

    @Test void physicalPdfPageRequiresLiveSessionAndMatchingEdition() throws Exception {
        var part = new java.io.ByteArrayOutputStream();
        part.write(("--cw\r\nContent-Disposition: form-data; name=\"file\"; filename=\"demo.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        try (var pdf = new org.apache.pdfbox.pdmodel.PDDocument()) {
            pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            var second = new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(800, 400));
            pdf.addPage(second);
            try (var stream = new org.apache.pdfbox.pdmodel.PDPageContentStream(pdf, second)) {
                stream.beginText();
                stream.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(
                        org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 16);
                stream.newLineAtOffset(80, 250);
                stream.showText("Python data analysis. Verify each left join by order and store.");
                stream.endText();
            }
            var raw = new java.io.ByteArrayOutputStream();
            pdf.save(raw);
            part.write(raw.toByteArray());
        }
        part.write("\r\n--cw--\r\n".getBytes(StandardCharsets.US_ASCII));
        var data = envelope(request(teacher, BASE + "?courseId=" + course + "&resourceTitle=demo&resourceType=PDF&draft=true")
                .header("Content-Type", "multipart/form-data; boundary=cw")
                .POST(HttpRequest.BodyPublishers.ofByteArray(part.toByteArray())).build(), 200);
        var url = data.get("fileUrl").asText();
        String preview = start(teacher, url);
        var page = request(0, preview + "/pages/2").GET().build();
        var response = client.send(page, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(response.headers().firstValue("Content-Type")).contains("image/png");
        var picture = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(response.body()));
        assertThat(picture.getWidth()).isEqualTo(1600);
        assertThat(picture.getHeight()).isEqualTo(800);
        assertThat(HttpClient.newHttpClient().send(page, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(404);
        read(0, preview + "/pages/0", 404);
        read(0, preview + "/pages/3", 404);
        envelope(request(teacher, preview).DELETE().build(), 200);
        read(0, preview + "/pages/2", 404);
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
        read(0, path + "/pages/1", 415);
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

    private JsonNode summary(long id) throws Exception {
        var rows = envelope(request(teacher, BASE + "?courseId=" + course).GET().build(), 200);
        for (var row : rows) if (row.path("id").asLong() == id) return row;
        throw new AssertionError("Missing edition " + id);
    }

    private JsonNode adopt(long who, long id, String stamp, List<Long> audience, int code) throws Exception {
        var body = json.writeValueAsString(Map.of("seriesVersion", stamp, "classIds", audience));
        return envelope(request(who, BASE + "/" + id + "/adopt?courseId=" + course)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(), code);
    }

    @Test void draftThenClassSpecificPublicationKeepsOtherReadersCitationsAndFutureClasses() throws Exception {
        String auth = "Bearer user-" + teacher;
        long morning = enrolled(course), afternoon = enrolled(room);
        long node = graph.createNode(auth, new CreateKnowledgeNodeRequest(course, null, "print", "P",
                null, "基础", 1, null), 0L).getId();
        var first = upload("morning.py", "&draft=false", 200);
        long source = first.path("id").asLong();
        String original = first.path("fileUrl").asText();
        var proof = editions.confirm(auth, course, source, first.path("version").asLong(), List.of(0), "原例");
        String locator = BASE + "/" + source + "/citation?courseId=" + course + "&graphVersion=1&nodeId=" + node
                + "&revision=1&version=" + proof.version() + "&classId=";
        String morningPreview = start(morning, original), otherPreview = start(afternoon, original);
        String stamp = summary(source).path("seriesVersion").asText();
        String part = "&previousId=" + source + "&previousVersion=" + proof.version() + "&draft=true&seriesVersion=" + stamp;
        var draft = upload("afternoon.py", part, 200);
        long target = draft.path("id").asLong();
        String replacement = draft.path("fileUrl").asText();
        var state = summary(target);
        assertThat(state.path("seriesId").asLong()).isEqualTo(source);
        assertThat(state.path("seriesVersion").asText()).hasSize(64).isNotEqualTo(stamp);
        assertThat(state.path("restorable").asBoolean()).isFalse();
        assertThat(summary(source).path("active").asBoolean()).isTrue();
        read(0, morningPreview, 200);
        read(0, otherPreview, 200);
        read(afternoon, replacement, 404);
        read(morning, replacement, 404);
        envelope(request(teacher, locator + course).GET().build(), 200);
        envelope(request(teacher, locator + room).GET().build(), 200);

        long count = stored();
        upload("duplicate.py", part, 409);
        assertThat(stored()).isEqualTo(count);
        String newStamp = state.path("seriesVersion").asText();
        adopt(teacher, target, newStamp, List.of(room), 409);
        String selected = ",\"draft\":false,\"audience\":[" + room + "]";
        edit(target, 0, selected, 409);
        edit(target, 0, selected + ",\"seriesVersion\":\"" + stamp + "\"", 409);
        read(afternoon, replacement, 404);
        edit(target, 0, selected + ",\"seriesVersion\":\"" + newStamp + "\"", 200);
        var liveSource = summary(source);
        assertThat(liveSource.path("audience").asText()).isEqualTo("," + course + ",");
        assertThat(liveSource.path("futureClasses").asBoolean()).isTrue();
        assertThat(liveSource.path("version").asLong()).isGreaterThan(proof.version());
        assertThat(liveSource.path("citationVersion").asLong()).isEqualTo(proof.version());
        read(0, morningPreview, 200);
        read(0, otherPreview, 404);
        read(morning, original, 200);
        read(afternoon, original, 404);
        read(afternoon, replacement, 200);
        read(morning, replacement, 404);
        envelope(request(teacher, locator + course).GET().build(), 200);
        envelope(request(teacher, locator + room).GET().build(), 403);
        assertThat(editions.attachments(auth, course, course, Set.of(source))).singleElement()
                .satisfies(a -> assertThat(a.version()).isEqualTo(proof.version()));
        assertThatThrownBy(() -> editions.attachments(auth, course, room, Set.of(source)))
                .isInstanceOf(BusinessException.class);
        for (long person : List.of(morning, afternoon)) {
            var page = envelope(request(person, "/api/resources").GET().build(), 200);
            assertThat(page.path("records")).hasSize(1);
            assertThat(page.at("/records/0/id").asLong()).isEqualTo(person == morning ? source : target);
        }
        String usage = "/api/knowledge/v1/nodes/" + node + "/usage?courseId=" + course + "&graphVersion=1&classId=";
        assertThat(envelope(request(teacher, usage + course).GET().build(), 200).path("materials")).hasSize(1);
        assertThat(envelope(request(teacher, usage + room).GET().build(), 200).path("materials")).isEmpty();

        long additional = group(), newcomer = enrolled(additional);
        read(newcomer, original, 200);
        read(newcomer, replacement, 404);
        adopt(teacher, source, liveSource.path("seriesVersion").asText(), List.of(room), 409);
        String currentStamp = summary(source).path("seriesVersion").asText();
        adopt(user("TEACHER"), source, currentStamp, List.of(room), 403);
        adopt(teacher, source, currentStamp, List.of(room, 987654L), 403);
        adopt(teacher, source, currentStamp, List.of(), 400);
        read(afternoon, replacement, 200);
        adopt(teacher, source, currentStamp, List.of(room), 200);
        read(afternoon, original, 200);
        read(afternoon, replacement, 404);
        read(teacher, replacement, 200);
        assertThat(summary(source).path("audience").asText()).isEqualTo("*");
        assertThat(summary(target).path("active").asBoolean()).isFalse();
        assertThat(summary(target).path("restorable").asBoolean()).isTrue();
        adopt(teacher, target, currentStamp, List.of(room), 409);
        adopt(teacher, target, summary(target).path("seriesVersion").asText(), List.of(room), 200);
        read(afternoon, replacement, 200);
        read(afternoon, original, 404);
        read(morning, original, 200);
        read(newcomer, original, 200);
    }

    @Test void archivedRoomRetainsItsAssignmentWhileOtherClassSwitchesAndCannotBeChosenForAdoption() throws Exception {
        long member = enrolled(room), firstRoom = enrolled(course);
        var one = upload("one.py", "&audience=" + room + "&audience=" + course, 200);
        long id = one.path("id").asLong();
        String prior = one.path("fileUrl").asText();
        var archived = classes.findById(room).orElseThrow();
        archived.setStatus("ARCHIVED");
        classes.saveAndFlush(archived);
        var two = upload("two.py", "&previousId=" + id + "&previousVersion=0&draft=false&audience=" + course, 200);
        long next = two.path("id").asLong();
        String url = two.path("fileUrl").asText();
        read(member, prior, 404);
        read(member, url, 404);
        read(firstRoom, url, 200);
        adopt(teacher, next, summary(next).path("seriesVersion").asText(), List.of(room), 403);
        archived.setStatus("OPEN");
        classes.saveAndFlush(archived);
        read(member, prior, 200);
        read(member, url, 404);
        envelope(request(teacher, "/api/resources/" + id).DELETE().build(), 200);
        assertThat(summary(id).path("restorable").asBoolean()).isFalse();
        adopt(teacher, id, summary(id).path("seriesVersion").asText(), List.of(room), 409);
        read(member, prior, 404);
        read(teacher, prior, 404);
        read(firstRoom, url, 200);
    }

    @Test void staleAdoptionsCannotReopenAWithdrawnDraftOrAnOriginalWithMissingBytes() throws Exception {
        long member = enrolled(room);
        var one = upload("one.py", "&audience=" + room, 200);
        long id = one.path("id").asLong();
        var two = upload("two.py", "&previousId=" + id + "&previousVersion=0&draft=false&audience=" + room, 200);
        long next = two.path("id").asLong();
        var state = summary(id);
        assertThat(state.path("restorable").asBoolean()).isTrue();
        String stamp = state.path("seriesVersion").asText();
        var path = Path.of(root.toString(), "originals", editionRepository.diskKey(id, course));
        Files.move(path, path.resolveSibling("missing.py"));
        adopt(teacher, id, stamp, List.of(room), 409);
        read(member, two.path("fileUrl").asText(), 200);
        edit(next, 0, ",\"draft\":true,\"seriesVersion\":\"" + stamp + "\"", 200);
        read(member, two.path("fileUrl").asText(), 404);
        var draft = summary(next);
        assertThat(draft.path("restorable").asBoolean()).isFalse();
        adopt(teacher, next, draft.path("seriesVersion").asText(), List.of(room), 409);
    }

    @Test void editingDefaultOrReplacingItKeepsExceptionsAndDoesNotLeakFutureStudentsToTheSpecialVersion() throws Exception {
        long first = enrolled(course), special = enrolled(room);
        var original = upload("default.py", "&draft=false", 200);
        long id = original.path("id").asLong();
        String branch = "&previousId=" + id + "&previousVersion=0&draft=false&audience=" + room;
        var second = upload("only-second.py", branch, 200);
        var state = summary(id);
        String stamp = state.path("seriesVersion").asText();
        String preserve = ",\"draft\":false,\"seriesVersion\":\"" + stamp + "\",\"keepScope\":true";
        edit(id, state.path("version").asLong(), preserve + ",\"audience\":[" + room + "]", 400);
        edit(id, state.path("version").asLong(), preserve, 200);
        state = summary(id);
        assertThat(state.path("futureClasses").asBoolean()).isTrue();
        assertThat(state.path("audience").asText()).isEqualTo("," + course + ",");
        String swap = "&previousId=" + id + "&previousVersion=" + state.path("version").asLong()
                + "&seriesVersion=" + state.path("seriesVersion").asText() + "&keepScope=true&draft=false";
        upload("bad.py", swap + "&audience=" + room, 400);
        var third = upload("new-default.py", swap, 200);
        assertThat(third.path("revision").asInt()).isEqualTo(3);
        assertThat(third.path("previousId").asLong()).isEqualTo(id);
        assertThat(summary(id).path("active").asBoolean()).isFalse();
        String newer = third.path("fileUrl").asText(), exception = second.path("fileUrl").asText();
        read(first, original.path("fileUrl").asText(), 404);
        read(first, newer, 200);
        read(first, exception, 404);
        read(special, newer, 404);
        read(special, exception, 200);
        long future = enrolled(group());
        read(future, newer, 200);
        read(future, exception, 404);
    }

    @Test void oldSingleRoomUploadsRemainSingleRoomWhenTheFirstReplacementIsASeparateDraft() throws Exception {
        var old = new CourseResource();
        old.setClassId(course);
        old.setUploaderId(teacher);
        old.setResourceTitle("旧班级例题");
        old.setResourceType("CODE");
        old.setFileName("legacy.py");
        old.setFileUrl("/uploads/legacy.py");
        old.setPreviewStatus("READY");
        old.setSortOrder(0);
        old.setDownloadEnabled(true);
        long id = resources.saveAndFlush(old).getId();
        long one = enrolled(course), two = enrolled(room);
        var next = upload("new.py", "&previousId=" + id + "&draft=true", 200);
        var state = summary(id);
        assertThat(state.path("audience").asText()).isEqualTo("," + course + ",");
        assertThat(state.path("restorable").asBoolean()).isFalse();
        String oldDetail = "/api/resources/" + id;
        envelope(request(one, oldDetail).GET().build(), 200);
        envelope(request(two, oldDetail).GET().build(), 404);
        read(two, next.path("fileUrl").asText(), 404);
        edit(next.path("id").asLong(), next.path("version").asLong(), ",\"draft\":false,\"audience\":[" + room
                + "],\"seriesVersion\":\"" + state.path("seriesVersion").asText() + "\"", 200);
        read(one, next.path("fileUrl").asText(), 404);
        read(two, next.path("fileUrl").asText(), 200);
        envelope(request(one, oldDetail).GET().build(), 200);
        envelope(request(two, oldDetail).GET().build(), 404);
    }

    @Test void concurrentAdoptionOfLegacyRetiredFileCommitsOnlyOnceAndNeverReplaysAnEarlierChoice() throws Exception {
        long student = enrolled(room);
        var previous = upload("old.py", "&draft=false&audience=" + room, 200);
        long id = previous.path("id").asLong();
        var latest = upload("today.py", "&previousId=" + id + "&previousVersion=0&draft=false&audience=" + room, 200);
        // Rows created before this feature have no explicit retirement marker.
        var legacy = editionRepository.findById(id).orElseThrow();
        legacy.retired = null;
        editionRepository.saveAndFlush(legacy);
        var state = summary(id);
        assertThat(state.path("active").asBoolean()).isFalse();
        assertThat(state.path("restorable").asBoolean()).isTrue();
        read(teacher, previous.path("fileUrl").asText(), 200);
        read(student, previous.path("fileUrl").asText(), 404);
        String before = state.path("seriesVersion").asText();
        var body = json.writeValueAsString(Map.of("seriesVersion", before, "classIds", List.of(room)));
        var req = request(teacher, BASE + "/" + id + "/adopt?courseId=" + course)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var left = client.sendAsync(req, HttpResponse.BodyHandlers.ofString());
        var right = client.sendAsync(req, HttpResponse.BodyHandlers.ofString());
        assertThat(List.of(json.readTree(left.get().body()).path("code").asInt(),
                json.readTree(right.get().body()).path("code").asInt())).containsExactlyInAnyOrder(200, 409);
        read(student, previous.path("fileUrl").asText(), 200);
        read(student, latest.path("fileUrl").asText(), 404);
        long target = latest.path("id").asLong();
        adopt(teacher, target, summary(id).path("seriesVersion").asText(), List.of(room), 200);
        adopt(teacher, id, before, List.of(room), 409);
        read(student, previous.path("fileUrl").asText(), 404);
        read(student, latest.path("fileUrl").asText(), 200);
    }

    @Test void narrowingAnExistingAudienceKeepsQuotedContentForRemainingReadersButAnActualEditInvalidatesIt() throws Exception {
        String auth = "Bearer user-" + teacher;
        long morning = enrolled(course), afternoon = enrolled(room);
        long node = graph.createNode(auth, new CreateKnowledgeNodeRequest(course, null, "print", "P",
                null, "基础", 1, null), 0L).getId();
        var shared = upload("example.py", "&draft=false", 200);
        String content = shared.path("fileUrl").asText();
        long id = shared.path("id").asLong();
        var proof = editions.confirm(auth, course, id, shared.path("version").asLong(), List.of(0), "课堂");
        String first = start(morning, content), second = start(afternoon, content);
        String link = BASE + "/" + id + "/citation?courseId=" + course + "&graphVersion=1&nodeId=" + node
                + "&revision=1&version=" + proof.version() + "&classId=";
        String scopeOnly = "{\"version\":" + proof.version() + ",\"draft\":false,\"audience\":[" + course
                + "],\"metadata\":{\"resourceTitle\":\"demo\",\"resourceType\":\"CODE\",\"knowledgeNodeIds\":[" + node + "]}}";
        envelope(request(teacher, BASE + "/" + id + "?courseId=" + course).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(scopeOnly)).build(), 200);
        var state = summary(id);
        assertThat(state.path("citationVersion").asLong()).isEqualTo(proof.version());
        read(0, first, 200);
        read(0, second, 404);
        envelope(request(teacher, link + course).GET().build(), 200);
        envelope(request(teacher, link + room).GET().build(), 403);
        String changed = "{\"version\":" + state.path("version").asLong() + ",\"draft\":false,"
                + "\"metadata\":{\"resourceTitle\":\"更正标题\",\"knowledgeNodeIds\":[]}}";
        envelope(request(teacher, BASE + "/" + id + "?courseId=" + course).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(changed)).build(), 200);
        read(0, first, 404);
        envelope(request(teacher, link + course).GET().build(), 409);
        assertThat(summary(id).path("citationVersion").asLong()).isGreaterThan(proof.version());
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
