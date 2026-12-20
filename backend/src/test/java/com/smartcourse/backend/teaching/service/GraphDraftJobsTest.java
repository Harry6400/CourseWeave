package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.teaching.RegisteredTeacherTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.GlobalExceptionHandler;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.GraphJobController;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static com.smartcourse.backend.teaching.service.GraphDraftJobs.Phase.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:graphjobs;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/graphjobs", "spring.jpa.hibernate.ddl-auto=create-drop",
        "teaching.ai.max-concurrent=1", "ai.provider=direct", "ai.model=mock", "ai.api-key=test-only"
})
class GraphDraftJobsTest extends RegisteredTeacherTest {
    private static final String API = "/api/ai/knowledge-graph-draft/jobs";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger calls = new AtomicInteger();
    private static volatile CountDownLatch entered, release;
    private static volatile boolean badSecond;
    private static HttpServer server;
    private String auth;
    private Long course;
    private MockMvc http;

    @Autowired GraphDraftJobs jobs;
    @Autowired MaterialJobs budget;
    @Autowired GraphJobController controller;
    @Autowired TeachingClassRepository classes;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired GraphCommands commands;
    @Autowired GraphImportService imports;

    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry registry) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0), 0);
        server.createContext("/v1/chat/completions", x -> {
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            calls.incrementAndGet();
            boolean second = body.contains("去重课堂");
            entered.countDown();
            try { release.await(10, TimeUnit.SECONDS); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            String name = second ? "去重课堂" : "连接课堂";
            String answer = """
                    {"nodes":[{"code":"A","name":"数据框","sourceIndex":1,"quote":"数据框"},
                    {"code":"B","name":"%s","sourceIndex":1,"quote":"%s"}],
                    "edges":[{"sourceCode":"A","targetCode":"B","relationType":"PREREQUISITE"}]}
                    """.formatted(name, second && badSecond ? "无中生有" : name);
            byte[] result = JSON.writeValueAsBytes(Map.of("choices", List.of(Map.of("message", Map.of("content", answer)))));
            x.sendResponseHeaders(200, result.length);
            x.getResponseBody().write(result);
            x.close();
        });
        server.start();
        registry.add("ai.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
    }

    @AfterAll static void close() { if (server != null) server.stop(0); }

    @BeforeEach
    void init() {
        auth = teacherAuth;
        var row = new TeachingClass();
        row.setClassName("模型联调");
        row.setSemester("秋");
        row.setCourseInfoJson("{\"courseName\":\"" + PythonCourse.TITLE + "\"}");
        row.setTeacherId(teacherId);
        row.setStatus("OPEN");
        course = classes.saveAndFlush(row).getId();
        http = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
        calls.set(0);
        entered = new CountDownLatch(1);
        release = new CountDownLatch(1);
        badSecond = false;
    }

    private MockMultipartFile file() {
        return new MockMultipartFile("file","lesson.txt","text/plain",
                ("数据框 连接课堂" + "甲".repeat(23900) + "\n数据框 去重课堂" + "乙".repeat(300))
                        .getBytes(StandardCharsets.UTF_8));
    }

    private void awaitFree() throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            try {
                budget.run(() -> true);
                return;
            } catch (BusinessException ex) {
                assertThat(ex.getCode()).isEqualTo(429);
                Thread.sleep(15);
            }
        } while (System.nanoTime() < end);
        throw new AssertionError("Worker did not release its permit");
    }

    @AfterEach void drain() throws Exception { release.countDown(); awaitFree(); }

    @Test
    void preflightRequiresApprovalThenReconcilesMultipleBatchesAndResumes() throws Exception {
        var body = http.perform(multipart(API).file(file()).header("Authorization",auth).param("courseId",course.toString()))
                .andExpect(jsonPath("$.data.phase").value("READY")).andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.prepared").doesNotExist()).andReturn().getResponse().getContentAsByteArray();
        String id = JSON.readTree(body).at("/data/id").asText();
        assertThat(jobs.current(auth,course)).isNull();
        assertThatThrownBy(() -> jobs.start(auth,course,id,1)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> jobs.get("Bearer user-" + anotherTeacher(),course,id)).isInstanceOf(BusinessException.class);
        assertThat(calls.get()).isZero();
        http.perform(post(API + "/" + id + "/start").header("Authorization",auth).param("courseId",course.toString())
                .param("approvedBatches","2")).andExpect(jsonPath("$.data.phase").value("RUNNING"));
        assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
        assertThat(jobs.start(auth,course,id,2).phase()).isEqualTo(RUNNING);
        assertThatThrownBy(() -> jobs.prepare(auth,course,file(),"")).isInstanceOf(BusinessException.class);
        assertThat(jobs.current(auth,course).completed()).isZero();
        assertThat(calls).hasValue(1);
        release.countDown();
        awaitFree();
        http.perform(get(API + "/" + id).header("Authorization",auth).param("courseId",course.toString()))
                .andExpect(jsonPath("$.data.phase").value("COMPLETE")).andExpect(jsonPath("$.data.completed").value(2))
                .andExpect(jsonPath("$.data.preview.draft.nodes.length()").value(3))
                .andExpect(jsonPath("$.data.preview.draft.edges.length()").value(2))
                .andExpect(jsonPath("$.data.preview.draft.edges[1].sourceCode").value("1-A"))
                .andExpect(jsonPath("$.data.preview.draft.nodes[2].location").value("第2段"));
        assertThat(calls).hasValue(2);
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).isEmpty();
        var result = jobs.current(auth,course);
        imports.confirm(auth,course,result.preview().id());
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(3);
        assertThat(jobs.current(auth,course)).isNull();
    }

    @Test
    void stoppingAnInflightCallPreventsSendingTheNextPart() throws Exception {
        var job = jobs.prepare(auth,course,file(),"");
        jobs.start(auth,course,job.id(),2);
        assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
        http.perform(delete(API + "/" + job.id()).header("Authorization",auth).param("courseId",course.toString()))
                .andExpect(jsonPath("$.data.phase").value("CANCELLED"));
        release.countDown();
        awaitFree();
        assertThat(calls).hasValue(1);
        assertThat(jobs.get(auth,course,job.id()).phase()).isEqualTo(CANCELLED);
        assertThat(jobs.current(auth,course)).isNull();
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).isEmpty();
    }

    @Test
    void graphEditDuringInferenceInvalidatesAllBatches() throws Exception {
        var job = jobs.prepare(auth,course,file(),"");
        jobs.start(auth,course,job.id(),2);
        assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
        commands.createNode(auth,new CreateKnowledgeNodeRequest(course,null,"手工点","K",null,"基础",null,null),0L);
        release.countDown();
        awaitFree();
        assertThat(calls).hasValue(1);
        var failed = jobs.get(auth,course,job.id());
        assertThat(failed.phase()).isEqualTo(FAILED);
        assertThat(failed.preview()).isNull();
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).hasSize(1);
    }

    @Test
    void noPartialResultIfSecondBatchInventsAQuote() throws Exception {
        badSecond = true;
        release.countDown();
        var job = jobs.prepare(auth,course,file(),"");
        jobs.start(auth,course,job.id(),2);
        awaitFree();
        assertThat(calls).hasValue(2);
        var failed = jobs.get(auth,course,job.id());
        assertThat(failed.phase()).isEqualTo(FAILED);
        assertThat(failed.completed()).isOne();
        assertThat(failed.message()).contains("原文");
        assertThat(failed.preview()).isNull();
        assertThat(nodes.findByCourseIdAndDeletedFalse(course)).isEmpty();
    }
}
