package com.smartcourse.backend.teaching.grounding;

import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Passage;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** A small, explicit retrieval check. This is not a held-out teaching evaluation. */
class EvidenceSearchBenchmark {
    record Case(String goal, String evidence) {}
    private static final List<Case> CASES = List.of(
            new Case("遇到重复记录应该如何去重", "clean = frame.drop_duplicates('alert')"),
            new Case("按线路分组", "counts = frame.groupby('line').size()"),
            new Case("读入文件", "data = pd.read_csv(path)"),
            new Case("删除含空值的行", "valid = frame.dropna()"),
            new Case("检查编号是否唯一", "print(frame.alert.is_unique)"),
            new Case("用两列合并", "a.merge(b, on=['day','line'])"),
            new Case("sort_values", "data.sort_values('time')"),
            new Case("如何保留前导零", "前导零示例。用 dtype=str 保留编号。"),
            new Case("哪个记录来自左表", "pd.merge(a, b, indicator=True)"),
            new Case("怎样避免一对多造成的行数不符", "核对每个键对应的右侧记录数。"));

    // Added after the first tuning round, then used to refine operation facets. Competing APIs and paraphrases, one correct excerpt per goal.
    // Keep these fixtures separate from CASES. Report misses as evidence for follow-up evaluation.
    private static final List<Case> CHALLENGE = List.of(
            new Case("怎样用零填补空单元格", "prices.fillna(0)"),
            new Case("如何去掉存在缺测的样本", "prices.dropna()"),
            new Case("只想找出来哪些格子没有值", "prices.isna()"),
            new Case("每一班共有几种不同的编号", "scores.groupby('class_id').student_id.nunique()"),
            new Case("按班级分组做平均数", "scores.groupby('class_id').score.mean()"),
            new Case("核对 read_excel 的工作表选项", "table = pd.read_excel(path, sheet_name=1)"),
            new Case("读取逗号分隔文件时指定编码", "table = pd.read_csv(path, encoding='utf-8')"),
            new Case("用学生和学期两个字段连接成绩表", "roster.merge(scores, on=['student_id', 'term'])"),
            new Case("左表不能丢记录", "roster.merge(scores, on='student_id', how='left')"),
            new Case("怎么标出重复出现过的行", "roster.duplicated(keep=False)"),
            new Case("去重只想留最后一条", "roster.drop_duplicates(keep='last')"),
            new Case("按分数从高往低排", "scores.sort_values('score', ascending=False)"));

    @Test
    void competingOperations() {
        List<Passage> quotes = new ArrayList<>();
        for (var item : CHALLENGE) {
            quotes.add(new Passage(quotes.size() + 1, 1, 0, "课堂练习", 1, "数据处理",
                    item.evidence(), "第 1 页", null, true));
        }
        for (boolean expand : List.of(false, true)) {
            int first = 0, firstThree = 0, noMatch = 0;
            for (var item : CHALLENGE) {
                var ranking = EvidenceRanker.rank(quotes, item.goal(), expand);
                if (!ranking.get(0).lexicalMatch()) {
                    noMatch++;
                    continue; // Do not reward an arbitrary order on a zero-score query.
                }
                var hits = ranking.stream().filter(EvidenceRanker.Ranked::lexicalMatch)
                        .map(r -> r.passage().quote()).toList();
                if (hits.get(0).equals(item.evidence())) first++;
                if (hits.stream().limit(3).anyMatch(item.evidence()::equals)) firstThree++;
                else if (expand) System.out.printf("CW_HARD_MISS %s got=%s%n", item.goal(), hits.get(0));
            }
            System.out.printf("CW_HARD expand=%s queries=%d rank@1=%d rank@3=%d noMatch=%d%n",
                    expand, CHALLENGE.size(), first, firstThree, noMatch);
            if (expand) assertThat(firstThree).isGreaterThanOrEqualTo(7);
            assertThat(first).isLessThanOrEqualTo(firstThree);
            assertThat(firstThree + noMatch).isLessThanOrEqualTo(CHALLENGE.size());
        }
    }

    private static List<Passage> input(int n) {
        var data = new ArrayList<Passage>();
        for (int i = 0; i < n; i++) {
            String quote = i < CASES.size() ? CASES.get(i).evidence : "Python 表格练习，第 " + i + " 个教学示例。";
            data.add(new Passage(i+1,1,0,"教学材料",1,"数据处理",quote,"第 1 页",null,true));
        }
        Collections.reverse(data);
        return data;
    }

    // Measure the cost of verifying uniqueness outside the 12 visible results.
    // Keep database, I/O and model latency separate. Never gate CI on machine-specific timings.
    @Test void measureOperationCheckAtTheClassroomScanLimit() {
        var data = new ArrayList<Passage>();
        data.add(new Passage(2000, 1, 0, "课程练习", 1, "分组聚合",
                "x.groupby('site').hours.median()", "第1格", null, true, 1, null));
        for (int i = 1; i < 2000; i++) {
            data.add(new Passage(i, 1, 0, "课程练习", 1, "分组聚合",
                    "x.groupby('site_" + i + "').hours.mean()", "第2格", null, true, 2, null));
        }
        String goal = "groupby median()";
        var candidates = EvidenceSelection.inspect(EvidenceRanker.rank(data, goal));
        assertThat(candidates).hasSize(12);
        long[] nanos = new long[60];
        for (int i = -15; i < nanos.length; i++) {
            long start = System.nanoTime();
            var selected = EvidenceSelection.choose(candidates, goal, false, data);
            if (i >= 0) nanos[i] = System.nanoTime() - start;
            assertThat(selected.index()).isZero();
        }
        Arrays.sort(nanos);
        System.out.printf(Locale.ROOT, "CW_CHOICE quotes=%d runs=%d p50=%.3fms p95=%.3fms%n",
                data.size(), nanos.length, nanos[29]/1e6, nanos[56]/1e6);
        data.set(1999, new Passage(1999, 1, 0, "另一份讲义", 1, "分组聚合",
                data.get(0).quote(), "第8格", null, true, 8, null));
        assertThat(EvidenceSelection.choose(candidates, goal, false, data).index()).isNegative();
    }

    @Test void measureFilteredQuotes() {
        var data = input(250);
        int lexical = 0, top = 0, top3 = 0;
        for (var item : CASES) {
            var baseline = EvidenceRanker.rank(data, item.goal, false);
            if (baseline.get(0).passage().quote().equals(item.evidence)) lexical++;
            var ranking = EvidenceRanker.rank(data,item.goal);
            if (ranking.get(0).passage().quote().equals(item.evidence)) top++;
            else System.out.printf("CW_MISS %s got=%s expected=%s%n",item.goal,ranking.get(0).passage().quote(),item.evidence);
            if (ranking.stream().limit(3).anyMatch(r -> r.passage().quote().equals(item.evidence))) top3++;
        }
        long[] nanos = new long[200];
        for (int i=0; i<nanos.length+50; i++) {
            var item = CASES.get(i % CASES.size());
            long start = System.nanoTime();
            var result = EvidenceRanker.rank(data,item.goal);
            long elapsed = System.nanoTime() - start;
            if (i>=50) nanos[i-50] = elapsed;
            assertThat(result).hasSize(12);
        }
        Arrays.sort(nanos);
        System.out.printf(Locale.ROOT, "CW_RETRIEVAL quotes=%d topics=1 queries=%d bm25@1=%d rank@1=%d rank@3=%d p50=%.3fms p95=%.3fms%n",
                data.size(), CASES.size(), lexical, top, top3, nanos[99]/1e6, nanos[189]/1e6);
        assertThat(top).isGreaterThanOrEqualTo(8);
    }
}
