package com.smartcourse.backend.teaching.grounding;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.GroundingRequests.Generate;
import com.smartcourse.backend.teaching.grounding.EvidenceSearch.Source;
import com.smartcourse.backend.teaching.service.AiChatService;
import com.smartcourse.backend.teaching.service.MaterialJobs;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class GroundedPrompts {
    @Schema(name = "GroundedPromptQuestion")
    public record Question(String key, String prompt, String expected, String variation) {}
    @Schema(name = "GroundedPromptResult")
    public record Result(List<Question> questions) {}
    private record Input(String ref, String topic, String quote) {}
    private final EvidenceSearch search;
    private final AiChatService chat;
    private final MaterialJobs jobs;
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public GroundedPrompts(EvidenceSearch search, AiChatService chat, MaterialJobs jobs) {
        this.search = search;
        this.chat = chat;
        this.jobs = jobs;
    }

    public Result generate(String auth, Long courseId, Long classId, Generate request) {
        var query = request.query();
        return jobs.run(() -> {
            var report = search.find(auth, courseId, classId, query);
            var selected = select(report, request.keys());
            if (!report.modelReady()) throw new BusinessException(503, "未配置教学模型，可使用本地建议");
            // No database transaction, tools, retries, or student context during inference.
            var answer = parse(chat.groundedQuestions(context(query.goal(), selected)), selected);
            select(search.find(auth, courseId, classId, query), request.keys());
            return answer;
        });
    }

    private static List<Source> select(EvidenceSearch.Report report, List<String> keys) {
        var byId = new HashMap<String,Source>();
        report.matches().forEach(source -> byId.put(source.key(), source));
        if (!byId.keySet().containsAll(keys))
            throw new BusinessException(409, "备课范围或资料已变化，请重新检索并核对引文");
        return keys.stream().map(byId::get).toList();
    }

    static String context(String goal, List<Source> sources) {
        var parts = new ArrayList<Input>();
        for (var source : sources) {
            parts.add(new Input("S" + (parts.size() + 1), source.topic(), source.quote()));
        }
        try {
            return JSON.writeValueAsString(Map.of("goal", goal, "sources", parts));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(502, "模型结果未通过引文或格式校验，已丢弃本次拟稿，可继续使用本地建议");
    }

    private static String field(JsonNode item, String name) {
        var text = item.path(name);
        if (!text.isTextual() || text.asText().isBlank() || text.asText().length() > 360) throw invalid();
        return text.asText().strip();
    }

    // Verify a reference belongs to this request and its support occurs literally. Semantics still need review.
    static Result parse(String response, List<Source> sources) {
        if (response == null || response.length() > 32_768) throw invalid();
        try {
            var data = JSON.readTree(response);
            if (data == null || !data.isObject() || data.size() != 1) throw invalid();
            var items = data.path("questions");
            if (!items.isArray() || items.size() != sources.size()) throw invalid();
            var questions = new Question[sources.size()];
            for (JsonNode item : items) {
                if (item.size() != 5) throw invalid();
                String ref = field(item, "ref");
                if (!ref.matches("S[1-4]")) throw invalid();
                int index = ref.charAt(1) - '1';
                if (index >= questions.length || questions[index] != null) throw invalid();
                Source source = sources.get(index);
                String support = field(item, "support");
                if (support.length() < Math.min(source.quote().strip().length(), 4)
                        || !source.quote().contains(support)) throw invalid();
                questions[index] = new Question(source.key(), field(item, "prompt"),
                        field(item, "expected"), field(item, "variation"));
            }
            return new Result(List.of(questions));
        } catch (JsonProcessingException ex) {
            throw invalid();
        }
    }
}
