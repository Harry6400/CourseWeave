package com.smartcourse.backend.teaching.extraction;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft.Edge;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft.Node;
import com.smartcourse.backend.teaching.inspection.PrivacyScan;

import java.util.*;
import java.util.regex.Pattern;

import static com.smartcourse.backend.teaching.extraction.PythonTopic.*;

/** Build one evidenced candidate per concept, never executing supplied code. State is scoped to one upload. */
public final class PythonExtractor {
    public record Match(String code, String kind, int occurrences, String detail) {}
    public record Rationale(String sourceCode, String targetCode, String kind, String reason) {}
    public record Review(int units, int matchedUnits, int excluded, List<Match> matches, List<Rationale> links) {}
    public record Extraction(AiKnowledgeGraphDraft draft, Review review) {}

    private record Example(PythonTopic topic, boolean operation, String location, String quote, int offset, String detail) {}
    private record Link(PythonTopic source, PythonTopic target) {}
    private record Definition(PythonTopic topic, String location, int columns) {}
    private static final Pattern SET = Pattern.compile("^([a-zA-Z_]\\w{0,62})\\s*=(?!=)");
    private static final Pattern ID = Pattern.compile("(?<![.\\w])[a-zA-Z_]\\w*");
    private static final Pattern CHANGED = Pattern.compile(
            "^\\s*(?:(?:del|for)\\s+([a-zA-Z_]\\w*)\\b|([a-zA-Z_]\\w*)\\s*(?:\\[.*?\\]\\s*=|[+*\\-]=|\\.(?:append|extend|insert|pop|remove|clear)\\s*\\())");
    private static final Pattern CONTENTS = Pattern.compile("^(目录|索引|contents)([：:\\s]|$)|(?:\\.{3,}|…{2,})\\s*\\d+", Pattern.CASE_INSENSITIVE);
    private static final List<Link> SUGGESTIONS = List.of(
            new Link(TYPES, FILE), new Link(TYPES, BRANCH), new Link(TYPES, FRAME),
            new Link(COLLECTIONS, LOOP), new Link(LOOP, COMPREHENSION), new Link(COLLECTIONS, FRAME),
            new Link(FUNCTION, OBJECT), new Link(FUNCTION, TEST), new Link(MODULE, ARRAY),
            new Link(FILE, MISSING), new Link(FRAME, FILTER), new Link(FRAME, DEDUP),
            new Link(FRAME, MERGE), new Link(MERGE, MULTI), new Link(FRAME, MULTI),
            new Link(FILTER, GROUP), new Link(GROUP, PIVOT), new Link(GROUP, PLOT),
            new Link(MULTI, TEST), new Link(MULTI, ANALYSIS));

    private final Map<PythonTopic, Example> examples = new LinkedHashMap<>();
    private final Map<PythonTopic, Integer> counts = new EnumMap<>(PythonTopic.class);
    private final Map<String, Definition> bindings = new HashMap<>();
    private final Map<Link, Rationale> traces = new LinkedHashMap<>();
    private int units, matchedUnits, excluded;

    private PythonExtractor() {}

    public static Extraction extract(List<SourceBlocks.Block> blocks) {
        var engine = new PythonExtractor();
        for (var block : blocks) {
            if (block.code()) {
                for (var line : PythonLines.read(block)) engine.scan(line, true);
            } else {
                engine.scan(new PythonLines.Line(block.location(), block.text(), block.text(), false), false);
            }
        }
        return engine.result();
    }

    private void scan(PythonLines.Line line, boolean code) {
        if (++units > 20_000) throw new BusinessException(413, "材料超过两万条语句或段落，请按章拆分");
        if (!code && line.raw().length() < 240 && CONTENTS.matcher(line.raw().strip()).find()) return;
        if (code && !bindings.isEmpty()) {
            var changed = CHANGED.matcher(line.visible());
            if (changed.find()) bindings.remove(changed.group(1) != null ? changed.group(1) : changed.group(2));
        }
        List<Example> local = new ArrayList<>();
        for (var topic : PythonTopic.values()) {
            var example = candidate(topic, line, code);
            if (example == null) continue;
            if (PrivacyScan.sensitive(example.quote())) {
                excluded++;
                continue;
            }
            local.add(example);
            counts.merge(topic, 1, Integer::sum);
            examples.merge(topic, example, (a, b) -> {
                if (a.operation() != b.operation()) return b.operation() ? b : a;
                return a.quote().length() < 12 && b.quote().length() >= 12 ? b : a;
            });
        }
        if (!local.isEmpty()) matchedUnits++;
        if (code) trace(line, local);
    }

    private Example candidate(PythonTopic topic, PythonLines.Line line, boolean code) {
        var matcher = topic.operation.matcher(line.visible());
        while (matcher.find()) {
            if (topic == MERGE || topic == MULTI) {
                var keys = MergeKeys.inspect(line.visible(), matcher.end(), line.visible().length());
                Definition binding = code && !line.nested() && keys.variable() != null ? bindings.get(keys.variable()) : null;
                boolean composite = (binding == null ? keys.columns() : binding.columns()) > 1;
                if (composite != (topic == MULTI)) continue;
                var found = excerpt(topic, line, matcher.start(), composite ? keys.end() : matcher.end(), true);
                if (!composite || binding == null || found == null) return found;
                return new Example(topic, true, found.location(), found.quote(), found.offset(),
                        "按" + binding.location() + " 对 " + keys.variable() + " 的赋值推测有 "
                                + binding.columns() + " 个键，请复核运行时的值");
            }
            return excerpt(topic, line, matcher.start(), matcher.end(), true);
        }
        if (!code) {
            var mention = topic.mention.matcher(line.raw());
            if (mention.find()) return excerpt(topic, line, mention.start(), mention.end(), false);
        }
        return null;
    }

    private static Example excerpt(PythonTopic topic, PythonLines.Line line, int start, int end, boolean operation) {
        String raw = line.raw();
        if (end - start > 180) return null;
        int left = Math.max(0, start - Math.min(48, 180 - (end - start)));
        int right = Math.min(raw.length(), left + 180);
        if (Character.isLowSurrogate(raw.charAt(left))) left++;
        if (right < raw.length() && Character.isLowSurrogate(raw.charAt(right))) right--;
        return new Example(topic, operation, line.location(), raw.substring(left, right).strip(), start, null);
    }

    // A lexical def-use chain suggests an association, never a mandatory prerequisite or a runtime fact.
    private void trace(PythonLines.Line line, List<Example> found) {
        String code = line.visible();
        var assignment = SET.matcher(code.stripLeading());
        String target = assignment.find() ? assignment.group(1) : null;
        if (line.nested() || code.startsWith("%") || code.startsWith("!")) {
            if (target != null) bindings.remove(target);
            return;
        }
        var operation = found.stream().max(Comparator.comparingInt(Example::offset)).orElse(null);
        if (operation != null) {
            var ids = ID.matcher(code);
            if (target != null) ids.region(assignment.end(), code.length());
            while (ids.find() && traces.size() < 80) {
                if (ids.end() < code.length() && code.charAt(ids.end()) == '=') continue;
                var def = bindings.get(ids.group());
                if (def == null || def.topic() == operation.topic()) continue;
                var pair = new Link(def.topic(), operation.topic());
                traces.putIfAbsent(pair, new Rationale(def.topic().code(), operation.topic().code(), "FLOW",
                        def.location() + " 定义 " + ids.group() + "，" + line.location() + " 使用同名变量"));
            }
        }
        if (target != null) {
            if (operation == null) bindings.remove(target);
            else {
                int columns = operation.topic() == COLLECTIONS
                        ? MergeKeys.literalList(code.substring(assignment.end()).strip()) : 0;
                bindings.put(target, new Definition(operation.topic(), line.location(), columns));
            }
        }
    }

    private Extraction result() {
        if (examples.isEmpty()) throw new BusinessException(422, excluded > 0
                ? "仅找到疑似含隐私的片段，请脱敏后再试" : "没有识别到可引用的 Python 知识点，请检查材料正文或手动建点");
        var nodes = new ArrayList<Node>();
        var matches = new ArrayList<Match>();
        for (var found : examples.values()) {
            var t = found.topic();
            nodes.add(new Node(t.title, t.code(), t.description, t.difficulty, 0, null, found.location(), found.quote()));
            matches.add(new Match(t.code(), found.operation() ? "OPERATION" : "MENTION", counts.get(t), found.detail()));
        }
        var links = new ArrayList<>(traces.values());
        for (var pair : SUGGESTIONS) {
            if (!examples.containsKey(pair.source()) || !examples.containsKey(pair.target())) continue;
            links.add(new Rationale(pair.source().code(), pair.target().code(), "SEQUENCE",
                    "按 Python 课程常见讲解顺序建议，请按本班情况确认"));
        }
        var edges = links.stream().map(link -> new Edge(link.sourceCode(), link.targetCode(),
                link.kind().equals("FLOW") ? "RELATED" : "PREREQUISITE", 1)).toList();
        return new Extraction(new AiKnowledgeGraphDraft(List.copyOf(nodes), edges),
                new Review(units, matchedUnits, excluded, List.copyOf(matches), List.copyOf(links)));
    }
}
