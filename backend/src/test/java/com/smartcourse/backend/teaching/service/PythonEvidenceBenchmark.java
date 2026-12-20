package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Fragment;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Hit;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** Run independently with mvn "-Dtest=PythonEvidenceBenchmark" test. All data are synthetic. */
class PythonEvidenceBenchmark {
    private record Topic(String name, List<String> aliases, String example) {}

    // Freeze the first-four baseline for the six concepts actually present in the fixture.
    private static final List<Topic> TOPICS = List.of(
            new Topic("多键连接", List.of("merge(", "多键合并"), "trips.merge(alerts, on=['line','day'])"),
            new Topic("文件读取", List.of("open(", "read_csv("), "df = pd.read_csv('lesson.csv')"),
            new Topic("缺失值", List.of(".fillna(", ".dropna(", ".isna("), "df.fillna(0)"),
            new Topic("数据去重", List.of(".drop_duplicates("), "df.drop_duplicates('alert')"),
            new Topic("分组聚合", List.of(".groupby("), "df.groupby('line').size()"),
            new Topic("函数定义", List.of("def "), "def count_alerts(df):"));

    private static List<Hit> firstFour(List<Fragment> parts, List<KnowledgeNode> nodes) {
        var hits = new ArrayList<Hit>();
        var texts = parts.stream().map(f -> f.text().toLowerCase(Locale.ROOT)).toList();
        for (var n : nodes) {
            if (!"CONFIRMED".equals(n.getStatus())) continue;
            String name = n.getNodeName().strip().toLowerCase(Locale.ROOT);
            var terms = new LinkedHashSet<String>();
            terms.add(name);
            for (var topic : TOPICS) if (name.contains(topic.name())) terms.addAll(topic.aliases());
            int found = 0;
            for (int i = 0; i < parts.size() && found < 4; i++) {
                var f = parts.get(i);
                for (String term : terms) {
                    int at = texts.get(i).indexOf(term);
                    if (at < 0) continue;
                    hits.add(new Hit(n.getId(), n.getNodeName(), term, f.number(), f.location(), f.second(),
                            MaterialEvidence.excerpt(f.text(), at, term.length(), 26),
                            MaterialEvidence.excerpt(f.text(), at, term.length(), 72)));
                    found++;
                    break;
                }
            }
        }
        return hits;
    }

    private static long time(Supplier<List<Hit>> run) {
        long start = System.nanoTime();
        var hits = run.get();
        long elapsed = System.nanoTime() - start;
        if (hits.size() < TOPICS.size()) throw new AssertionError("Unexpectedly empty benchmark");
        return elapsed;
    }

    @Test
    void retrieveWorkedExamplesWithPartialHeadingNoise() {
        compare(6, 60);
        compare(150, 3000);
    }

    private static void compare(int graphSize, int fillerLines) {
        var nodes = new ArrayList<KnowledgeNode>();
        for (int i = 0; i < graphSize; i++) {
            var n = new KnowledgeNode();
            n.setId((long)i + 1);
            n.setNodeName(i < TOPICS.size() ? TOPICS.get(i).name() : "其他知识点" + i);
            n.setStatus("CONFIRMED");
            nodes.add(n);
        }
        var parts = new ArrayList<Fragment>();
        // 0...5 leading headings per topic, followed by a worked example of each in reverse topic order.
        for (int i = 0; i < TOPICS.size(); i++) {
            for (int k = 0; k < i; k++) add(parts, TOPICS.get(i).name());
        }
        for (int i = 0; i < fillerLines; i++) add(parts, "记录 " + i + " 说明：先核对这一行的日期与线路，再按不同时间段比较告警事件的平均次数。");
        for (int i = TOPICS.size() - 1; i >= 0; i--) add(parts, TOPICS.get(i).example());

        Supplier<List<Hit>> before = () -> firstFour(parts,nodes);
        Supplier<List<Hit>> after = () -> MaterialEvidence.match(parts,nodes);
        long[] old = new long[100], ranked = new long[100];
        for (int i = -40; i < old.length; i++) {
            if (i < 0) { time(before); time(after); }
            else if (i % 2 == 0) { old[i] = time(before); ranked[i] = time(after); }
            else { ranked[i] = time(after); old[i] = time(before); }
        }
        Arrays.sort(old);
        Arrays.sort(ranked);
        System.out.printf(Locale.ROOT, "PY_EVIDENCE fragments=%d nodes=%d chars=%d firstFour: recall@1=%d/6 recall@4=%d/6 p50=%.3fms p95=%.3fms ranked: recall@1=%d/6 recall@4=%d/6 p50=%.3fms p95=%.3fms%n",
                parts.size(), nodes.size(), parts.stream().mapToInt(f -> f.text().length()).sum(),
                count(before.get(),1), count(before.get(),4), old[49]/1e6, old[94]/1e6,
                count(after.get(),1), count(after.get(),4), ranked[49]/1e6, ranked[94]/1e6);
        assertThat(count(before.get(),4)).isEqualTo(4);
        assertThat(count(after.get(),1)).isEqualTo(6);
    }

    private static void add(List<Fragment> parts, String text) {
        int n = parts.size()+1;
        parts.add(new Fragment(n, "第"+n+"段", null, text));
    }

    private static long count(List<Hit> hits, int k) {
        return TOPICS.stream().filter(t -> hits.stream().filter(h -> h.name().equals(t.name()))
                .limit(k).anyMatch(h -> h.quote().equals(t.example()))).count();
    }
}
