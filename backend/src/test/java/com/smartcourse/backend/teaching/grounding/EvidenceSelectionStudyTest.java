package com.smartcourse.backend.teaching.grounding;

import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Passage;
import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Ranked;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Fixed synthetic weather notebook excerpts. Each goal needs one complete, directly linked example. */
class EvidenceSelectionStudyTest {
    // Different resources can have the same file name, revision and cell number.
    private static Passage example(long id, long node, String topic, String code) {
        return new Passage(id, 1, 0, "气象观测.ipynb", node, topic, code, "第3个单元格", null, true);
    }

    private static final Passage MAX = example(31, 1, "分组聚合", "samples.groupby('station').rain.max()");
    private static final Passage MEAN = example(32, 1, "分组聚合", "samples.groupby('station').rain.mean()");
    private static final Passage SUM = example(33, 1, "分组聚合", "samples.groupby('station').rain.sum()");
    private static final Passage DROP = example(34, 2, "缺失值", "samples.dropna(subset=['rain'])");
    private static final Passage ZERO = example(35, 2, "缺失值", "samples['rain'].fillna(0)");
    private static final Passage MASK = example(36, 2, "缺失值", "samples['rain'].isna()");
    private static final Passage MARK = example(37, 3, "数据去重", "samples.duplicated('sensor_id', keep=False)");
    private static final Passage LAST = example(38, 3, "数据去重", "samples.drop_duplicates('sensor_id', keep='last')");
    private static final Passage READ = new Passage(39, 1, 0, "采集.ipynb", 4, "文件读取",
            "samples = pd.read_csv('weather.csv', encoding='utf-8')", "第1个单元格", null, false);
    private static final List<Passage> POOL = List.of(MAX, MEAN, SUM, DROP, ZERO, MASK, MARK, LAST, READ);

    private record Goal(String text, Passage expected) {}

    private static final List<Goal> EXPLICIT_OPERATIONS = List.of(
            new Goal("按站点分组求平均雨量", MEAN),
            new Goal("按站点分组合计雨量", SUM),
            new Goal("删除雨量缺失的记录", DROP),
            new Goal("用零填充雨量空值", ZERO),
            new Goal("检测空值", MASK),
            new Goal("标记重复的传感器编号", MARK),
            new Goal("传感器编号去重保留最后一条", LAST));
    private static final List<Goal> PARAPHRASES = List.of(
            new Goal("按站点分组求雨量峰值", MAX),
            new Goal("缺测雨量一律补成零", ZERO),
            new Goal("同一传感器最后一条上报覆盖之前的记录", LAST));
    private static final String PREREQUISITE_ONLY = "读取文件时指定编码";
    private static final List<String> UNRELATED = List.of("观测站的海拔是多少", "气压计多久校准一次");
    private static final List<String> UNSUPPORTED_OPERATIONS = List.of(
            "按站点分组求雨量中位数", "用上一次观测值向前填充空值", "按传感器编号去重只保留第一条");

    // Frozen baseline before checking the requested operation. Count one choice per nonblank goal.
    private static Optional<Passage> preselection(List<Ranked> ranking) {
        return ranking.stream().filter(item -> item.passage().direct() && item.lexicalMatch())
                .map(Ranked::passage).findFirst();
    }

    @Test
    void compareOperationCheckedSelectionWithoutChangingTheRanking() {
        var goals = Stream.concat(EXPLICIT_OPERATIONS.stream(), PARAPHRASES.stream()).toList();
        int right = 0;
        for (var goal : goals) {
            var ranking = EvidenceRanker.rank(POOL, goal.text());
            int i = EvidenceSelection.choose(EvidenceSelection.inspect(ranking), goal.text(), false, POOL).index();
            if (i >= 0) {
                assertThat(ranking.get(i).passage()).as(goal.text()).isEqualTo(goal.expected());
                right++;
            } else {
                assertThat(EXPLICIT_OPERATIONS).as(goal.text()).doesNotContain(goal);
            }
        }
        var unsupported = Stream.of(UNRELATED, List.of(PREREQUISITE_ONLY), UNSUPPORTED_OPERATIONS)
                .flatMap(List::stream).toList();
        for (var text : unsupported) {
            var ranking = EvidenceRanker.rank(POOL, text);
            assertThat(EvidenceSelection.choose(EvidenceSelection.inspect(ranking), text, false, POOL).index()).as(text).isNegative();
        }
        System.out.printf("WEATHER checked right=%d skipped=%d unsupported=%d automaticUnsupported=0%n",
                right, goals.size() - right, unsupported.size());
    }

    @Test
    void sameTitleAndLocationDoNotIdentifyTheOperation() {
        for (var goal : List.of(new Goal("mean", MEAN), new Goal("sum", SUM), new Goal("max", MAX))) {
            var ranking = EvidenceRanker.rank(POOL, goal.text());
            assertThat(ranking).extracting(Ranked::passage).contains(MEAN, SUM, MAX);
            assertThat(preselection(ranking)).as(goal.text()).contains(goal.expected());
        }
    }

    @Test
    void prerequisiteIsVisibleButDoesNotLicenseAPreselection() {
        var ranking = EvidenceRanker.rank(POOL, PREREQUISITE_ONLY);
        assertThat(ranking).filteredOn(Ranked::lexicalMatch).extracting(Ranked::passage).containsExactly(READ);
        assertThat(preselection(ranking)).isEmpty();
    }

    @Test
    void compareRawPositionsWithOneAutomaticChoice() {
        // Count actual displayed positions before any filtering. Even a coincidental fallback counts here.
        var goals = Stream.concat(EXPLICIT_OPERATIONS.stream(), PARAPHRASES.stream()).toList();
        int first = 0, fallbackFirst = 0, topThree = 0, right = 0, wrong = 0, skipped = 0;
        for (var goal : goals) {
            var ranking = EvidenceRanker.rank(POOL, goal.text());
            var passages = ranking.stream().map(Ranked::passage).toList();
            int index = passages.indexOf(goal.expected());
            if (index == 0) first++;
            if (index == 0 && !ranking.get(0).lexicalMatch()) fallbackFirst++;
            if (index >= 0 && index < 3) topThree++;
            var selected = preselection(ranking);
            if (EXPLICIT_OPERATIONS.contains(goal)) assertThat(selected).as(goal.text()).contains(goal.expected());
            if (selected.isEmpty()) skipped++;
            else if (selected.get().equals(goal.expected())) right++;
            else wrong++;
            if (!selected.equals(Optional.of(goal.expected()))) {
                System.out.printf("WEATHER goal=%s expected=%d rawRank=%s selected=%s%n",
                        goal.text(), goal.expected().resourceId(), index < 0 ? "absent" : index + 1,
                        selected.map(p -> Long.toString(p.resourceId())).orElse("none"));
            }
        }
        System.out.printf("WEATHER answerable=%d first=%d fallbackFirst=%d topThree=%d right=%d wrong=%d skipped=%d%n",
                goals.size(), first, fallbackFirst, topThree, right, wrong, skipped);
    }

    @Test
    void measureUnwarrantedChoicesIncludingRelatedButUnsupportedOperations() {
        int rawChoices = 0, automaticChoices = 0;
        var goals = Stream.of(UNRELATED, List.of(PREREQUISITE_ONLY), UNSUPPORTED_OPERATIONS)
                .flatMap(List::stream).toList();
        for (var goal : goals) {
            var ranking = EvidenceRanker.rank(POOL, goal);
            if (!ranking.isEmpty()) rawChoices++;
            var selected = preselection(ranking);
            if (UNRELATED.contains(goal)) assertThat(selected).as(goal).isEmpty();
            if (selected.isPresent()) {
                automaticChoices++;
                System.out.printf("WEATHER unsupported=%s selected=%d%n", goal, selected.get().resourceId());
            }
        }
        System.out.printf("WEATHER noDirectAnswer=%d rawChoices=%d automaticChoices=%d%n",
                goals.size(), rawChoices, automaticChoices);
    }
}
