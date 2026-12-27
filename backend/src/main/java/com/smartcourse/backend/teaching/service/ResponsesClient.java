package com.smartcourse.backend.teaching.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.LoggerFactory;

/** One explicit call per batch. Never forward this provider's key to a compatible third-party gateway. */
final class ResponsesClient {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final AtomicInteger count = new AtomicInteger();

    String complete(HttpClient client, String apiKey, String endpoint, String model,
                    String instructions, String context, boolean graph, int limit) throws IOException, InterruptedException {
        String base = endpoint.strip().replaceAll("/+$", "");
        if (!base.equals("https://api.openai.com/v1") || !"gpt-6-luna".equals(model)) {
            throw new BusinessException(400, "本验收配置仅支持 OpenAI 官方地址及 gpt-6-luna");
        }
        var body = payload(model, instructions, context, graph);
        var request = HttpRequest.newBuilder(URI.create(base + "/responses"))
                .header("Authorization", "Bearer " + apiKey).header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(120))
                .POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body))).build();
        if (limit < 1 || count.getAndUpdate(n -> n < limit ? n + 1 : n) >= limit) {
            throw new BusinessException(429, "本次服务的模型调用次数已用完，请先核对用量");
        }
        var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new BusinessException(502, "OpenAI 请求失败，HTTP " + response.statusCode()
                    + diagnostic(response.body()) + "。未自动重试");
        }
        JsonNode root = JSON.readTree(response.body());
        if (root != null) {
            var usage = root.path("usage");
            LoggerFactory.getLogger(ResponsesClient.class).info(
                    "Responses model={} input={} output={} status={}", model,
                    usage.path("input_tokens").asInt(-1), usage.path("output_tokens").asInt(-1),
                    "completed".equals(root.path("status").asText()) ? "completed" : "incomplete");
        }
        return parse(root);
    }

    static Map<String, Object> payload(String model, String instructions, String context, boolean graph) {
        var body = new LinkedHashMap<String, Object>();
        body.put("model", model);
        body.put("input", List.of(Map.of("role", "system", "content", instructions),
                Map.of("role", "user", "content", context)));
        body.put("store", false);
        body.put("max_output_tokens", 8192);
        body.put("reasoning", Map.of("effort", "low"));
        if (graph) {
            body.put("text", Map.of("format", Map.of("type","json_schema", "name","course_graph",
                    "strict",true, "schema",graphSchema())));
        } else if (instructions.contains("JSON")) {
            body.put("text", Map.of("format", Map.of("type", "json_object")));
        }
        return body;
    }

    // The graph only needs one representation of its hierarchy. Its depth and containment edges
    // are derived by the server after verifying original excerpts and checking for cycles.
    private static Map<String,Object> graphSchema() {
        var string=Map.of("type","string");
        var number=Map.of("type","integer");
        var node=object(Map.of("code",string, "name",string, "description",string,
                "parentCode", Map.of("type",List.of("string","null")), "sourceIndex",number, "quote",string,
                "difficulty", Map.of("type","string","enum",List.of("入门","基础","进阶","综合"))));
        var edge=object(Map.of("sourceCode",string,"targetCode",string,
                "relationType",Map.of("type","string","enum",List.of("PREREQUISITE","RELATED","EXPLAINS","APPLIES_TO")),
                "weight",number));
        return object(Map.of("nodes",Map.of("type","array","items",node),
                "edges",Map.of("type","array","items",edge)));
    }

    private static Map<String,Object> object(Map<String,Object> fields) {
        return Map.of("type","object","properties",fields,"required",fields.keySet(),"additionalProperties",false);
    }

    /** Only return protocol identifiers. Provider messages can echo partial keys and excerpts. */
    static String diagnostic(byte[] raw) {
        try {
            var error = JSON.readTree(raw).path("error");
            String suffix = "";
            for (String field : List.of("type", "code", "param")) {
                String value = error.path(field).asText("");
                if (value.matches("[a-zA-Z][a-zA-Z0-9_./-]{0,59}") && !value.startsWith("sk-"))
                    suffix += " · " + value;
            }
            return suffix;
        } catch (Exception ignored) {
            return "";
        }
    }

    static String parse(JsonNode root) {
        if (root == null || !"completed".equals(root.path("status").asText()) || !root.path("output").isArray())
            throw new BusinessException(502, "模型未完成生成，未采用不完整内容");
        var content = new StringBuilder();
        for (var output : root.path("output")) {
            if (!"message".equals(output.path("type").asText()) ||
                    !"assistant".equals(output.path("role").asText())) continue;
            for (var part : output.path("content")) {
                if ("refusal".equals(part.path("type").asText()))
                    throw new BusinessException(422, "模型未接受本次材料，请核对内容");
                if ("output_text".equals(part.path("type").asText()) && part.path("text").isTextual())
                    content.append(part.path("text").asText());
            }
        }
        if (content.toString().isBlank()) throw new BusinessException(502, "模型没有返回有效文本");
        return content.toString();
    }
}
