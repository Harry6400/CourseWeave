package com.smartcourse.backend.teaching;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import static org.assertj.core.api.Assertions.assertThat;

/** Opt in with mvn -Dtest=GraphHttpBenchmark test. No external network, AI or existing database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "spring.datasource.url=jdbc:h2:mem:graph_bench;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class GraphHttpBenchmark extends RegisteredTeacherTest {
    @Value("${local.server.port}") int port;
    @Autowired TeachingClassRepository classes;
    @Autowired KnowledgeNodeRepository nodes;
    @Autowired KnowledgeEdgeRepository edges;
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final ObjectMapper json = new ObjectMapper();

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/knowledge/" + path))
                .timeout(Duration.ofSeconds(15)).header("Authorization", teacherAuth);
    }

    @Test
    void readAndValidate() throws Exception {
        var course = new TeachingClass();
        course.setTeacherId(teacherId);
        course.setClassName("本地基准班");
        course.setCourseInfoJson("{\"courseName\":\"Python编程与数据分析基础\"}");
        course.setSemester("秋");
        course.setStatus("OPEN");
        Long id = classes.saveAndFlush(course).getId();
        var points = nodes.saveAllAndFlush(IntStream.range(0, 150).mapToObj(i -> {
            var n = new KnowledgeNode();
            n.setNodeName("知识点 " + i);
            n.setCourseId(id);
            n.setLevel(0);
            n.setSourceType("MANUAL");
            n.setStatus("CONFIRMED");
            return n;
        }).toList());
        edges.saveAllAndFlush(IntStream.range(1, points.size()).mapToObj(i -> {
            var e = new KnowledgeEdge();
            e.setSourceNodeId(points.get(i - 1).getId());
            e.setTargetNodeId(points.get(i).getId());
            e.setRelationType("PREREQUISITE");
            e.setSourceType("MANUAL");
            e.setWeight(BigDecimal.ONE);
            return e;
        }).toList());
        String payload = """
                {"courseId":%d,"classId":%d,"graphVersion":0,"knowledgeNodeIds":[%d]}
                """.formatted(id, id, points.get(0).getId());
        run("graph", request("graph?courseId=" + id).GET().build(), 150);
        run("overview", request("v1/overview").GET().build(), 150);
        run("validate", request("v1/references/validate").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload)).build(), 1);
    }

    private long sample(HttpRequest request, int count) throws Exception {
        long start = System.nanoTime();
        var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        long elapsed = System.nanoTime() - start;
        assertThat(response.statusCode()).isEqualTo(200);
        var envelope = json.readTree(response.body());
        assertThat(envelope.path("code").asInt()).isEqualTo(200);
        var data = envelope.path("data");
        if (request.uri().getPath().endsWith("/overview")) {
            assertThat(data.path("confirmedCount").asInt()).isEqualTo(count);
            data = data.get("graph");
        }
        assertThat(data.path("nodes").size()).isEqualTo(count);
        return elapsed;
    }

    private void run(String name, HttpRequest request, int count) throws Exception {
        for (int i = 0; i < 30; i++) sample(request, count);
        var pool = Executors.newFixedThreadPool(8);
        try {
            long start = System.nanoTime();
            var futures = IntStream.range(0, 400).mapToObj(i -> pool.submit(() -> sample(request, count))).toList();
            long[] times = new long[futures.size()];
            for (int i = 0; i < times.length; i++) times[i] = futures.get(i).get(60, TimeUnit.SECONDS);
            long elapsed = System.nanoTime() - start;
            Arrays.sort(times);
            System.out.printf(Locale.ROOT, "CW_BENCH %s n=400 concurrency=8 p50=%.2fms p95=%.2fms p99=%.2fms rps=%.1f%n",
                    name, times[199] / 1e6, times[379] / 1e6, times[395] / 1e6, times.length * 1e9 / elapsed);
        } finally {
            pool.shutdownNow();
        }
    }
}
