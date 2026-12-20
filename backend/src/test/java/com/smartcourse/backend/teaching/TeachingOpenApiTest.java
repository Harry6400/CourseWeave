package com.smartcourse.backend.teaching;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.teaching.dto.PythonAdditions;
import com.smartcourse.backend.teaching.grounding.EvidenceSearch;
import com.smartcourse.backend.teaching.grounding.GroundedPrompts;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ResolvableType;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

/** Follow the published refs from each teaching operation through its envelope and nested records. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "spring.datasource.url=jdbc:h2:mem:teaching_openapi;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=create-drop", "ai.provider=disabled", "smart-course.mail.enabled=false",
        "teaching.material-private-dir=target/teaching-openapi-originals", "file.upload-dir=target/teaching-openapi-uploads"
})
class TeachingOpenApiTest {
    @Value("${local.server.port}") int port;
    @Autowired RequestMappingHandlerMapping mappings;
    private JsonNode document;
    private final List<String> problems = new ArrayList<>();
    private final Map<String, Class<?>> owners = new HashMap<>();

    @Test
    void documentedRequestsAndResponsesMatchTeachingRecords() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v3/api-docs"))
                .timeout(Duration.ofSeconds(20)).build();
        var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        document = new ObjectMapper().readTree(response.body());

        mappings.getHandlerMethods().forEach((mapping, handler) -> {
            if (!handler.getBeanType().getPackageName().equals("com.smartcourse.backend.teaching.controller")) return;
            for (String path : mapping.getPatternValues()) {
                for (var verb : mapping.getMethodsCondition().getMethods()) {
                    var operation = document.path("paths").path(path).path(verb.name().toLowerCase(Locale.ROOT));
                    verifyOperation(handler.getMethod(), operation, verb + " " + path);
                }
            }
        });
        assertThat(problems).as("Published teaching schemas").isEmpty();
        assertThat(owners.values()).contains(PythonAdditions.Selection.class, EvidenceSearch.Source.class,
                GroundedPrompts.Question.class);
    }

    private void verifyOperation(Method method, JsonNode operation, String label) {
        for (var parameter : method.getParameters()) {
            if (parameter.isAnnotationPresent(RequestBody.class)) {
                verify(ResolvableType.forType(parameter.getParameterizedType()),
                        content(operation.path("requestBody")), label + " body");
            }
        }
        if (method.getReturnType() == ApiResponse.class) {
            var envelope = content(operation.path("responses").path("200"));
            verify(ResolvableType.forMethodReturnType(method).getGeneric(0),
                    resolve(envelope).path("properties").path("data"), label + " data");
        }
    }

    private JsonNode content(JsonNode description) {
        var media = description.path("content");
        return media.path(media.has("application/json") ? "application/json" : "*/*").path("schema");
    }

    private JsonNode resolve(JsonNode schema) {
        String ref = schema.path("$ref").asText();
        return ref.startsWith("#/") ? document.at(ref.substring(1)) : schema;
    }

    private void verify(ResolvableType type, JsonNode schema, String path) {
        Class<?> raw = type.resolve();
        if (raw == null) return;
        if (Collection.class.isAssignableFrom(raw)) {
            verify(type.getGeneric(0), resolve(schema).path("items"), path + "[]");
        } else if (raw.isRecord()) {
            // A reused schema can appear valid when one record happens to be a subset of another.
            String ref = schema.path("$ref").asText();
            if (!ref.isEmpty()) {
                var owner = owners.putIfAbsent(ref, raw);
                if (owner == raw) return;
                if (owner != null) problems.add(path + " shares " + ref + " between " + owner + " and " + raw);
            }
            var properties = resolve(schema).path("properties");
            for (var field : raw.getRecordComponents()) {
                String name = field.getName();
                if (!properties.has(name)) {
                    problems.add(path + " missing " + name + " (" + raw.getCanonicalName() + ")");
                } else {
                    verify(ResolvableType.forType(field.getGenericType()), properties.get(name), path + "." + name);
                }
            }
        }
    }
}
