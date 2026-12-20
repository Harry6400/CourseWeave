package com.smartcourse.backend.teaching.grounding;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** BM25 over an already authorized, graph-filtered set of teacher-approved excerpts. */
final class EvidenceRanker {
    static final int LIMIT = 12;
    private static final double K1 = 1.2, B = 0.75;
    private static final Pattern WORDS = Pattern.compile("[a-z_][a-z_0-9]*|\\p{IsHan}+");
    record Passage(long resourceId, int revision, long edit, String title, long nodeId, String topic,
                   String quote, String location, Integer second, boolean direct, int fragmentNumber, String context) {
        Passage(long resourceId, int revision, long edit, String title, long nodeId, String topic,
                String quote, String location, Integer second, boolean direct) {
            this(resourceId, revision, edit, title, nodeId, topic, quote, location, second, direct, 0, null);
        }
    }
    record Ranked(Passage passage, String reason, boolean lexicalMatch) {}
    private record Counts(Map<String, Integer> tf, int length) {}
    private record Score(Passage passage, double value, String match) {}
    private record Duplicate(long nodeId, String text) {}

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT);
    }

    // Keep Python identifiers intact. Adjacent Chinese characters work without a training corpus.
    private static Counts terms(String value, boolean expand) {
        String text = normalize(value);
        Map<String, Integer> terms = new LinkedHashMap<>();
        var parts = WORDS.matcher(text);
        int length = 0;
        while (parts.find()) {
            String word = parts.group();
            if (word.charAt(0) < 128) {
                if (word.length() < 2) continue;
                terms.merge(word, 1, Integer::sum);
                length++;
            } else {
                for (int pos = 0; pos + 1 < word.length(); pos++) {
                    terms.merge(word.substring(pos, pos + 2), 1, Integer::sum);
                    length++;
                }
            }
        }
        if (expand) PythonVocabulary.expand(text, terms);
        return new Counts(terms, Math.max(1, length));
    }

    static List<Ranked> rank(List<Passage> input, String goal) {
        return rank(input, goal, true);
    }

    // Keep scoring, data and ties identical when measuring the domain vocabulary in isolation.
    static List<Ranked> rank(List<Passage> input, String goal, boolean expand) {
        if (input.isEmpty()) return List.of();
        var query = terms(goal, expand).tf().keySet();
        var df = new HashMap<String, Integer>();
        var documents = new ArrayList<Counts>(input.size());
        int total = 0;
        for (var p : input) {
            var doc = terms(p.quote(), expand);
            documents.add(doc);
            total += doc.length();
            for (var token : doc.tf().keySet()) {
                if (query.contains(token)) df.merge(token, 1, Integer::sum);
            }
        }
        double average = (double) total / input.size();
        var scores = new ArrayList<Score>(input.size());
        for (int i = 0; i < input.size(); i++) {
            var doc = documents.get(i);
            double norm = K1 * (1 - B + B * doc.length() / average);
            double sum = 0, largest = 0, strongestIdentifier = 0;
            String identifier = "";
            String match = "";
            for (var entry : doc.tf().entrySet()) {
                String word = entry.getKey();
                if (!df.containsKey(word)) continue;
                double freq = entry.getValue();
                double idf = Math.log1p((input.size() - df.get(word) + .5) / (df.get(word) + .5));
                double value = idf * freq * (K1 + 1) / (freq + norm);
                // An operation like is_unique has more intent than an incidental two-character noun.
                if (word.startsWith("~")) value *= 1.6;
                // Explain an exact code match even when its broader concept contributes more.
                if (!word.startsWith("~") && word.charAt(0) < 128 && value > strongestIdentifier) {
                    strongestIdentifier = value;
                    identifier = word;
                }
                if (value > largest) {
                    largest = value;
                    match = word;
                }
                sum += value;
            }
            scores.add(new Score(input.get(i), sum, identifier.isEmpty() ? match : identifier));
        }
        scores.sort(Comparator.comparing(Score::value).reversed()
                .thenComparing(s -> s.passage().resourceId(), Comparator.reverseOrder()));
        return diversify(scores, !goal.isBlank());
    }

    // Prefer a first excerpt for each target over many repetitions of a single concept.
    private static List<Ranked> diversify(List<Score> scores, boolean hasGoal) {
        var seen = new HashSet<Duplicate>();
        var covered = new HashSet<Long>();
        var result = new ArrayList<Ranked>();
        for (boolean first : new boolean[]{true, false}) {
            for (boolean direct : new boolean[]{true, false}) {
                for (var score : scores) {
                    var p = score.passage();
                    if (p.direct() != direct || first && covered.contains(p.nodeId())) continue;
                    if (!seen.add(new Duplicate(p.nodeId(), normalize(p.quote())))) continue;
                    covered.add(p.nodeId());
                    String reason = direct ? "已确认关联目标知识点" : "已确认关联直接先修";
                    if (!score.match().isEmpty()) {
                        reason += score.match().startsWith("~")
                                ? " · 相关术语「" + score.match().substring(1) + "」"
                                : " · 命中「" + score.match() + "」";
                    } else if (hasGoal) {
                        reason += " · 仅图谱关联，未命中目标用词，请核对原文";
                    }
                    result.add(new Ranked(p, reason, !score.match().isEmpty()));
                    if (result.size() == LIMIT) return result;
                }
            }
        }
        return result;
    }
}
