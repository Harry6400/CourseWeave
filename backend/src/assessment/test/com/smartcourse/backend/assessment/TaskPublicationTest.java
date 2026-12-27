package com.smartcourse.backend.assessment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:taskpublication;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class TaskPublicationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired PlatformTransactionManager transactions;
    private static final ObjectMapper JSON = new ObjectMapper();

    @BeforeEach
    void setup() {
        // A separate committed fixture per case lets JDBC check what survived each HTTP request.
        for (var table : List.of("grade_item", "task_submission", "exam_attempt", "learning_task",
                "teaching_knowledge_reference", "teaching_graph_revision", "knowledge_node",
                "class_student", "teaching_class", "`user`")) {
            db.update("delete from " + table);
        }
        for (int id : List.of(1, 2)) {
            db.update("""
                    insert into `user` (id,username,password_hash,real_name,user_type,status,deleted)
                    values (?,?,'unused','合成教师','TEACHER','ENABLED',false)
                    """, id, "teacher" + id);
        }
        room(10, 1, "课程甲", "OPEN");
        room(11, 1, "课程甲", "OPEN");
        room(12, 1, "课程乙", "OPEN");
        room(13, 1, "课程甲", "ARCHIVED");
        room(20, 2, "课程甲", "OPEN");
        db.update("insert into teaching_graph_revision (course_id,revision) values (10,5),(12,1),(20,1)");
        db.update("""
                insert into knowledge_node (id,course_id,node_name,level,source_type,status,deleted) values
                (41,10,'左连接',1,'MANUAL','CONFIRMED',false),
                (42,10,'内连接',1,'MANUAL','CONFIRMED',false),
                (43,10,'草稿',1,'MANUAL','DRAFT',false),
                (44,10,'已删除',1,'MANUAL','CONFIRMED',true),
                (45,12,'另一课程',1,'MANUAL','CONFIRMED',false),
                (46,20,'另一教师',1,'MANUAL','CONFIRMED',false)
                """);
    }

    private void room(int id, int teacher, String course, String state) {
        db.update("""
                insert into teaching_class (id,class_name,teacher_id,semester,status,class_type,course_info_json,deleted)
                values (?,'同名班',?,'秋',?,'COURSE',?,false)
                """, id, teacher, state, "{\"courseName\":\"" + course + "\"}");
    }

    private JsonNode call(MockHttpServletRequestBuilder request, int code) throws Exception {
        var result = mvc.perform(request.header("Authorization", "Bearer user-1"))
                .andExpect(status().isOk()).andReturn().getResponse();
        var json = JSON.readTree(result.getContentAsByteArray());
        assertThat(json.path("code").asInt()).as(json.toString()).isEqualTo(code);
        return json.path("data");
    }

    private JsonNode write(MockHttpServletRequestBuilder request, Object body, int code) throws Exception {
        return call(request.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsBytes(body)), code);
    }

    private Map<String, Object> task(int classId, String state, List<?> ids) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("classId", classId);
        body.put("courseId", 10);
        body.put("graphVersion", 5);
        body.put("knowledgeNodeIds", ids);
        body.put("status", state);
        body.put("taskTitle", "原始标题");
        body.put("taskType", "HOMEWORK");
        body.put("submitMethod", "TEXT");
        body.put("totalScore", 10);
        body.put("startAt", LocalDateTime.now().minusHours(2).toString());
        body.put("deadlineAt", LocalDateTime.now().plusDays(1).toString());
        return body;
    }

    private void seed(int id, int room, String state, String type, boolean expired) {
        db.update("""
                insert into learning_task (id,class_id,creator_id,task_title,task_type,submit_method,
                    total_score,allow_late_submit,status,deadline_at,deleted,knowledge_node_ids_json)
                values (?,?,?,'旧任务',?,'TEXT',10,false,?,?,false,'[]')
                """, id, room, room == 20 ? 2 : 1, type, state, LocalDateTime.now().plusDays(expired ? -1 : 1));
    }

    private List<Map<String, Object>> stored() {
        return db.queryForList("select * from learning_task order by id");
    }

    @Test
    void repeatedListAndDetailReadsLeaveBothTeachersAndTheirSubmissionsUntouched() throws Exception {
        seed(101, 10, "DRAFT", "HOMEWORK", false);
        seed(102, 11, "DRAFT", "HOMEWORK", false);
        seed(103, 10, "CLOSED", "HOMEWORK", false);
        seed(104, 20, "DRAFT", "HOMEWORK", false);
        seed(105, 10, "PUBLISHED", "CHECKIN", true);
        seed(106, 10, "CLOSED", "VIDEO", true);
        seed(107, 11, "GRADED", "EXAM", false);
        db.update("insert into class_student (class_id,student_id,joined_at,status,deleted) values (10,91,now(),'ACTIVE',false)");
        var before = stored();
        for (int i = 0; i < 2; i++) {
            var records = call(get("/api/tasks?classId=10&status=DRAFT"), 200).path("records");
            assertThat(records.size()).isOne();
            assertThat(records.get(0).path("id").asInt()).isEqualTo(101);
            assertThat(call(get("/api/tasks"), 200).path("total").asInt()).isEqualTo(6);
            assertThat(call(get("/api/tasks?classId=20"), 200).path("total").asInt()).isZero();
            assertThat(call(get("/api/tasks/101"), 200).path("status").asText()).isEqualTo("DRAFT");
            assertThat(call(get("/api/tasks/103"), 200).path("status").asText()).isEqualTo("CLOSED");
            call(get("/api/tasks/105"), 200);
            call(get("/api/tasks/105/submissions"), 200);
            call(get("/api/tasks/106/submissions"), 200);
        }
        assertThat(stored()).isEqualTo(before);
        assertThat(db.queryForList("select * from task_submission")).isEmpty();
        assertThat(db.queryForList("select * from grade_item")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"HOMEWORK","EXAM","CHECKIN","READING","VIDEO"})
    void publishRequiresConfirmedCourseNodesAndReturnsTheRecordedReference(String type) throws Exception {
        var request = task(11, "PUBLISHED", List.of());
        request.put("taskType", type);
        write(post("/api/tasks"), request, 400);
        request.remove("knowledgeNodeIds");
        write(post("/api/tasks"), request, 400);
        request.put("knowledgeNodeIds", List.of(42,41,42));
        var saved = write(post("/api/tasks"), request, 200);
        assertThat(saved.path("classId").asInt()).isEqualTo(11);
        assertThat(saved.path("courseId").asInt()).isEqualTo(10);
        assertThat(saved.path("graphVersion").asInt()).isEqualTo(5);
        assertThat(saved.path("referenceId").asLong()).isPositive();
        assertThat(JSON.readTree(saved.path("knowledgeNodeIdsJson").asText())).hasSize(2);
        assertThat(db.queryForObject("select count(*) from teaching_knowledge_reference where id=? and course_id=10 and class_id=11",
                Integer.class, saved.get("referenceId").asLong())).isOne();
        assertThat(stored()).hasSize(1);
    }

    @Test
    void rejectsInvalidIdsWrongRoomAndStaleGraphWithoutCreatingAnything() throws Exception {
        for (int invalid : List.of(43,44,45,46,900015)) {
            write(post("/api/tasks"), task(10, "PUBLISHED", List.of(41,invalid)), 422);
        }
        write(post("/api/tasks"), task(10, "PUBLISHED", List.of(0)), 400);
        write(post("/api/tasks"), task(12, "PUBLISHED", List.of(41)), 403);
        write(post("/api/tasks"), task(13, "PUBLISHED", List.of(41)), 409);
        write(post("/api/tasks"), task(20, "PUBLISHED", List.of(41)), 404);
        var body = task(10, "PUBLISHED", List.of(41));
        body.put("graphVersion", 4);
        write(post("/api/tasks"), body, 409);
        body.remove("graphVersion");
        write(post("/api/tasks"), body, 400);
        assertThat(stored()).isEmpty();
        assertThat(db.queryForList("select * from teaching_knowledge_reference")).isEmpty();
    }

    @Test
    void malformedNumbersCannotBeRoundedDownToAValidSelection() throws Exception {
        for (String key : List.of("classId","courseId","graphVersion","knowledgeNodeIds")) {
            var request = task(11, "PUBLISHED", List.of(41));
            if ("knowledgeNodeIds".equals(key)) request.put(key, List.of(41,42.75));
            else request.put(key, ((Number) request.get(key)).doubleValue() + 0.5);
            write(post("/api/tasks"), request, 400);
        }
        assertThat(stored()).isEmpty();
        var created = write(post("/api/tasks"), task(11,"PUBLISHED",List.of(41)),200);
        var before = stored();
        var url = "/api/tasks/" + created.path("id").asLong();
        write(put(url), Map.of("courseId",10,"graphVersion",5,"knowledgeNodeIds",List.of(42.5)),400);
        write(put(url), Map.of("courseId",10,"graphVersion",5.9,"knowledgeNodeIds",List.of(42)),400);
        assertThat(stored()).isEqualTo(before);
    }

    @Test
    void failedDraftPublishAndEditsPreserveEveryFieldAndTheLastValidReference() throws Exception {
        var saved = write(post("/api/tasks"), task(11, "DRAFT", List.of()), 200);
        String url = "/api/tasks/" + saved.get("id").asLong();
        var draft = stored();
        write(put(url), Map.of("status","PUBLISHED","taskTitle","不应写入"), 400);
        write(put(url), Map.of("status","PUBLISHED","knowledgeNodeIds",List.of(45),"courseId",10,"graphVersion",5), 422);
        assertThat(stored()).isEqualTo(draft);
        var published = write(put(url), Map.of("status","PUBLISHED","courseId",10,"graphVersion",5,
                "knowledgeNodeIds",List.of(41)), 200);
        assertThat(published.get("status").asText()).isEqualTo("PUBLISHED");
        var before = stored();
        write(put(url), Map.of("knowledgeNodeIds",List.of(),"taskTitle","不应写入"), 400);
        write(put(url), Map.of("knowledgeNodeIds",List.of(44),"courseId",10,"graphVersion",5), 422);
        db.update("update teaching_graph_revision set revision=6 where course_id=10");
        write(put(url), Map.of("taskTitle","旧版本静默覆盖"), 409);
        assertThat(stored()).isEqualTo(before);
        var changed = write(put(url), Map.of("courseId",10,"graphVersion",6,
                "knowledgeNodeIds",List.of(42),"taskTitle","重新核对"), 200);
        assertThat(changed.get("referenceId")).isNotEqualTo(published.get("referenceId"));
        assertThat(changed.get("taskTitle").asText()).isEqualTo("重新核对");
        assertThat(changed.get("knowledgeNodeIdsJson").asText()).isEqualTo("[42]");
    }

    @Test
    void storedDraftSelectionIsRecheckedOnStatusOnlyPublish() throws Exception {
        var draft = task(11, "DRAFT", List.of(41));
        draft.put("taskType", "EXAM");
        draft.put("catalogNodeId", 31);
        draft.put("paperId", 81);
        var saved = write(post("/api/tasks"), draft, 200);
        var url = "/api/tasks/" + saved.get("id").asLong();
        db.update("update knowledge_node set deleted=true where id=41");
        write(put(url), Map.of("status","PUBLISHED"), 422);
        assertThat(call(get(url), 200).get("status").asText()).isEqualTo("DRAFT");
        db.update("update knowledge_node set deleted=false where id=41");
        var published = write(put(url), Map.of("status","PUBLISHED"), 200);
        assertThat(published.get("referenceId").asLong()).isPositive();
        assertThat(published.path("catalogNodeId").asInt()).isEqualTo(31);
        assertThat(published.path("paperId").asInt()).isEqualTo(81);
    }

    @Test
    void blankDraftAndNonOwnerEditsNeverConfirmReferences() throws Exception {
        var blank = task(11, "DRAFT", null);
        var saved = write(post("/api/tasks"), blank, 200);
        assertThat(saved.path("status").asText()).isEqualTo("DRAFT");
        seed(120,20,"DRAFT","HOMEWORK",false);
        var before = stored();
        write(put("/api/tasks/120"),Map.of("status","PUBLISHED","knowledgeNodeIds",List.of(41),
                "graphVersion",5,"courseId",10),4001);
        assertThat(stored()).isEqualTo(before);
        assertThat(db.queryForList("select * from teaching_knowledge_reference")).isEmpty();
    }

    @Test
    void rollbackDoesNotLeaveAnOrphanTeachingReference() {
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            try {
                write(post("/api/tasks"), task(11, "PUBLISHED", List.of(41)), 200);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            assertThat(stored()).hasSize(1);
            assertThat(db.queryForList("select id from teaching_knowledge_reference")).hasSize(1);
            tx.setRollbackOnly();
        });
        assertThat(stored()).isEmpty();
        assertThat(db.queryForList("select id from teaching_knowledge_reference")).isEmpty();
    }

    @Test
    void legacyIdsCannotSilentlyBecomeConfirmedEvenWhenANumberMatches() throws Exception {
        seed(101, 11, "DRAFT", "HOMEWORK", false);
        db.update("update learning_task set knowledge_node_ids_json='[41]' where id=101");
        var draft = stored();
        write(put("/api/tasks/101"), Map.of("status","PUBLISHED"), 400);
        write(put("/api/tasks/101"), Map.of("status","READY_TO_PUBLISH"), 400);
        write(put("/api/tasks/101"), Map.of("status","GRADED"), 400);
        assertThat(stored()).isEqualTo(draft);
        write(put("/api/tasks/101"), Map.of("status","PUBLISHED","courseId",10,"graphVersion",5,
                "knowledgeNodeIds",List.of(42)), 200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DRAFT","CLOSED"})
    void submissionAndGradingCannotReopenAnInactiveTask(String state) throws Exception {
        seed(101, 10, state, "HOMEWORK", false);
        seed(102, 10, state, "EXAM", false);
        db.update("insert into task_submission (id,task_id,student_id,status,deleted) values (60,101,91,'SUBMITTED',false)");
        db.update("insert into exam_attempt (id,task_id,paper_id,student_id,status) values (61,102,90,91,'SUBMITTED')");
        var before = stored();
        write(post("/api/tasks/101/submissions"), Map.of("studentId",92,"submitText","示例"), 409);
        write(put("/api/submissions/60/grade"), Map.of("score",7,"gradedBy",1), 409);
        write(put("/api/exam-attempts/61/grade"), Map.of("totalScore",8), 409);
        write(post("/api/tasks/101/missing-grade"), Map.of("studentId",92,"gradedBy",1), 409);
        call(post("/api/tasks/101/publish-grades"), 409);
        assertThat(stored()).isEqualTo(before);
        assertThat(db.queryForObject("select status from task_submission",String.class)).isEqualTo("SUBMITTED");
        assertThat(db.queryForObject("select status from exam_attempt",String.class)).isEqualTo("SUBMITTED");
        assertThat(db.queryForList("select * from grade_item")).isEmpty();
    }

    @Test
    void gradesForCompletionTasksAreOnlyMaterializedOnWrite() throws Exception {
        seed(101, 10, "PUBLISHED", "CHECKIN", true);
        db.update("""
                insert into class_student (class_id,student_id,joined_at,status,deleted)
                values (10,91,now(),'ACTIVE',false),(10,92,now(),'ACTIVE',false)
                """);
        db.update("""
                insert into task_submission (task_id,student_id,status,submit_at,deleted)
                values (101,91,'SUBMITTED',now(),false)
                """);
        call(get("/api/tasks"), 200);
        call(get("/api/tasks/101/submissions"), 200);
        assertThat(db.queryForList("select status from task_submission",String.class)).containsExactly("SUBMITTED");
        assertThat(call(post("/api/tasks/101/publish-grades"), 200).get("status").asText()).isEqualTo("GRADED");
        assertThat(db.queryForList("select score from grade_item order by student_id",Integer.class))
                .containsExactly(10,0);
    }

    @Test
    void publishedHomeworkAndExamsCanStillBeGraded() throws Exception {
        seed(101, 10, "PUBLISHED", "HOMEWORK", true);
        seed(102, 10, "PUBLISHED", "EXAM", true);
        var result = write(post("/api/tasks/101/submissions"), Map.of("studentId",91,"submitText","解答"), 200);
        write(put("/api/submissions/{id}/grade",result.get("id").asLong()), Map.of("score",8,"gradedBy",1), 200);
        db.update("insert into exam_attempt (id,task_id,paper_id,student_id,status) values (61,102,90,91,'SUBMITTED')");
        write(put("/api/exam-attempts/61/grade"), Map.of("totalScore",9), 200);
        for (var id : List.of(101,102)) {
            assertThat(call(get("/api/tasks/{id}",id),200).get("status").asText()).isEqualTo("READY_TO_PUBLISH");
            call(post("/api/tasks/{id}/publish-grades",id), 200);
        }
        assertThat(db.queryForList("select score from grade_item order by task_id",Integer.class)).containsExactly(8,9);
    }
}
